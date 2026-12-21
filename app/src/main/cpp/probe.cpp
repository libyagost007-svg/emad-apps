// صدى — المُكتشِف الأصلي (native prober)
// يبني android::AudioRecord مباشرةً عبر libaudioclient.so (نفس حيلة Cube/ACR)
// ويجرّب توليفات مصدر/توجيه أثناء مكالمة حقيقية ويقيس أعلى صوت لكل توليفة.
// كل محاولة محميّة بإشارة (SIGSEGV/SIGABRT/SIGBUS) حتى لا تُسقط التطبيق لو كان الحجم/التوقيع خطأ.

#include <jni.h>
#include <android/log.h>
#include <dlfcn.h>
#include <unistd.h>
#include <string.h>
#include <stdlib.h>
#include <stdint.h>
#include <setjmp.h>
#include <signal.h>
#include <string>
#include <vector>
#include <elf.h>
#include <stdio.h>

#define TAG "SadaProbe"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

// ثوابت الصوت من AOSP
static const int AUDIO_FORMAT_PCM_16_BIT = 0x1;
static const int AUDIO_CHANNEL_IN_MONO   = 0x10;
static const int AUDIO_SESSION_ALLOCATE  = 0;
static const int TRANSFER_DEFAULT        = 0;
static const int TRANSFER_SYNC           = 3;   // قراءة متزامنة بلا كولباك
static const int AUDIO_INPUT_FLAG_NONE   = 0;
static const int AUDIO_PORT_HANDLE_NONE  = 0;
static const int MIC_DIR_UNSPEC          = 0;

typedef void* (*loader_dlopen_t)(const char*, int, const void*);

// الباني الكامل (أندرويد 15: AttributionSourceState + const wp<IAudioRecordCallback>&)
typedef void (*ar_ctor_t)(void* thiz, int source, uint32_t sampleRate, int format,
                          int channelMask, const void* attributionSource, size_t frameCount,
                          const void* callbackWp, uint32_t notifFrames, int sessionId,
                          int transferType, int inputFlags, const void* attributes,
                          int selectedDeviceId, int micDirection, float micFieldDim);
typedef int     (*ar_initCheck_t)(void* thiz);
typedef int     (*ar_start_t)(void* thiz, int event, int triggerSession);
typedef ssize_t (*ar_read_t)(void* thiz, void* buffer, size_t size, bool blocking);
typedef void    (*ar_stop_t)(void* thiz);
typedef int     (*ar_setDev_t)(void* thiz, int deviceId);
typedef void    (*ar_dtor_t)(void* thiz);

static void* gLib = nullptr;
static ar_ctor_t     pCtor = nullptr;
static ar_initCheck_t pInit = nullptr;
static ar_start_t    pStart = nullptr;
static ar_read_t     pRead = nullptr;
static ar_stop_t     pStop = nullptr;
static ar_setDev_t   pSetDev = nullptr;
static ar_dtor_t     pDtor = nullptr;
static std::string   gInitMsg;

// حارس الانهيار
static sigjmp_buf gJmp;
static volatile sig_atomic_t gGuard = 0;
static struct sigaction gOldSegv, gOldAbrt, gOldBus;
static void onSig(int sig){ if(gGuard){ gGuard=0; siglongjmp(gJmp, sig); } else { _exit(139); } }
static void installGuards(){
    struct sigaction sa; memset(&sa,0,sizeof(sa));
    sa.sa_handler=onSig; sigemptyset(&sa.sa_mask); sa.sa_flags=0;
    sigaction(SIGSEGV,&sa,&gOldSegv);
    sigaction(SIGABRT,&sa,&gOldAbrt);
    sigaction(SIGBUS,&sa,&gOldBus);
}
static void removeGuards(){
    sigaction(SIGSEGV,&gOldSegv,nullptr);
    sigaction(SIGABRT,&gOldAbrt,nullptr);
    sigaction(SIGBUS,&gOldBus,nullptr);
}

// ===== إيجاد المكتبة وهي محمّلة في العملية + حلّ الرموز من جدولها =====
// (تجاوز قيد النطاق: لا نستعمل dlopen إطلاقاً، بل نقرأ المكتبة المحمّلة فعلاً)
struct Mod { uintptr_t base; std::string path; };

static bool findModule(const char* soname, Mod& out){
    FILE* f = fopen("/proc/self/maps", "r");
    if(!f) return false;
    char line[600];
    bool found = false;
    while(fgets(line, sizeof(line), f)){
        unsigned long a=0, b=0, o=0; char perms[8]={0}; char path[400]={0};
        int n = sscanf(line, "%lx-%lx %7s %lx %*s %*s %399s", &a, &b, perms, &o, path);
        if(n >= 5 && o == 0 && path[0] == '/'){
            const char* bn = strrchr(path, '/'); bn = bn ? bn+1 : path;
            if(strcmp(bn, soname) == 0){ out.base=(uintptr_t)a; out.path=path; found=true; break; }
        }
    }
    fclose(f);
    return found;
}

struct Syms {
    std::vector<char> buf;
    Elf64_Sym* sym=nullptr; size_t n=0; const char* str=nullptr;
    uintptr_t base=0; bool ok=false;
};

static void loadSyms(const Mod& m, Syms& s){
    FILE* f = fopen(m.path.c_str(), "rb");
    if(!f) return;
    fseek(f,0,SEEK_END); long sz=ftell(f); fseek(f,0,SEEK_SET);
    if(sz <= (long)sizeof(Elf64_Ehdr)){ fclose(f); return; }
    s.buf.resize(sz);
    size_t rd = fread(s.buf.data(),1,sz,f);
    fclose(f);
    if(rd != (size_t)sz) return;
    char* b = s.buf.data();
    Elf64_Ehdr* eh = (Elf64_Ehdr*)b;
    if(memcmp(eh->e_ident, ELFMAG, SELFMAG) != 0) return;
    Elf64_Shdr* sh = (Elf64_Shdr*)(b + eh->e_shoff);
    for(int i=0;i<eh->e_shnum;i++){
        if(sh[i].sh_type == SHT_DYNSYM){
            s.sym = (Elf64_Sym*)(b + sh[i].sh_offset);
            s.n   = sh[i].sh_size / sizeof(Elf64_Sym);
            s.str = b + sh[sh[i].sh_link].sh_offset;
        }
    }
    s.base = m.base;
    s.ok = (s.sym != nullptr && s.str != nullptr);
}

// يرجّع العنوان التشغيلي للرمز (base + st_value) داخل المكتبة المحمّلة فعلاً
static void* R(Syms& s, const char** names){
    for(int k=0; names[k]; k++)
        for(size_t i=0;i<s.n;i++)
            if(s.sym[i].st_value){
                const char* nm = s.str + s.sym[i].st_name;
                if(strcmp(nm, names[k]) == 0) return (void*)(s.base + s.sym[i].st_value);
            }
    return nullptr;
}

// مطابقة جزئية: أول رمز يحوي كل العبارات المطلوبة (needles)، مع إرجاع اسمه
static void* Rsub(Syms& s, std::initializer_list<const char*> needles, std::string* name){
    for(size_t i=0;i<s.n;i++){
        if(!s.sym[i].st_value) continue;
        const char* nm = s.str + s.sym[i].st_name;
        bool all=true;
        for(auto nd : needles) if(!strstr(nm, nd)){ all=false; break; }
        if(all){ if(name) *name = nm; return (void*)(s.base + s.sym[i].st_value); }
    }
    return nullptr;
}

// يجمع أسماء الرموز التي تحوي needle (للتشخيص)
static void dumpSyms(Syms& s, const char* needle, std::string& out, int maxN){
    int c=0;
    for(size_t i=0;i<s.n && c<maxN;i++){
        if(!s.sym[i].st_value) continue;
        const char* nm = s.str + s.sym[i].st_name;
        if(strstr(nm, needle)){ out += "  "; out += nm; out += "\n"; c++; }
    }
}

extern "C" JNIEXPORT jstring JNICALL
Java_ly_emad_sada_NativeProbe_init(JNIEnv* env, jclass){
    if(gLib) return env->NewStringUTF((std::string("already: ")+gInitMsg).c_str());

    Mod m; Syms s;
    const char* sonames[] = {"libaudioclient.so", "libmedia.so", nullptr};
    bool got=false;
    std::string tried;
    for(int i=0; sonames[i] && !got; i++){
        Mod mm;
        if(findModule(sonames[i], mm)){
            Syms ss; loadSyms(mm, ss);
            tried += std::string(sonames[i]) + (ss.ok?"(syms-ok) ":"(no-syms) ");
            if(ss.ok){ m=mm; s=std::move(ss); got=true; }
        } else {
            tried += std::string(sonames[i]) + "(not-mapped) ";
        }
    }
    if(!got){
        gInitMsg = std::string("فشل إيجاد المكتبة: ") + tried;
        LOGE("%s", gInitMsg.c_str());
        return env->NewStringUTF(gInitMsg.c_str());
    }

    // الباني: مطابقة جزئية (الاسم يختلف حسب إصدار أندرويد) — نطلب AttributionSourceState + audio_source_t
    std::string ctorName, setName;
    pCtor = (ar_ctor_t) Rsub(s, {"11AudioRecordC1E", "AttributionSourceState", "audio_source_t"}, &ctorName);
    if(!pCtor) pCtor = (ar_ctor_t) Rsub(s, {"11AudioRecordC2E", "AttributionSourceState", "audio_source_t"}, &ctorName);
    // set() كبديل محتمل
    void* pSet = Rsub(s, {"11AudioRecord3setE", "AttributionSourceState", "audio_source_t"}, &setName);

    const char* initN[]  = {"_ZNK7android11AudioRecord9initCheckEv", nullptr};
    pInit = (ar_initCheck_t) R(s, initN);  // غالباً inline وغير موجود — عادي
    const char* startN[] = {"_ZN7android11AudioRecord5startENS_11AudioSystem12sync_event_tE15audio_session_t",
                            "_ZN7android11AudioRecord5startENS_11AudioSystem12sync_event_tEi", nullptr};
    pStart = (ar_start_t) R(s, startN);
    const char* readN[]  = {"_ZN7android11AudioRecord4readEPvmb", nullptr};
    pRead = (ar_read_t) R(s, readN);
    const char* stopN[]  = {"_ZN7android11AudioRecord4stopEv", nullptr};
    pStop = (ar_stop_t) R(s, stopN);
    const char* devN[]   = {"_ZN7android11AudioRecord14setInputDeviceEi", nullptr};
    pSetDev = (ar_setDev_t) R(s, devN);
    const char* dtorN[]  = {"_ZN7android11AudioRecordD1Ev","_ZN7android11AudioRecordD2Ev", nullptr};
    pDtor = (ar_dtor_t) R(s, dtorN);

    gLib = (void*)1;   // جاهز
    char buf[256];
    snprintf(buf,sizeof(buf)," ctor=%d set=%d start=%d read=%d stop=%d setDev=%d dtor=%d",
             pCtor?1:0, pSet?1:0, pStart?1:0,pRead?1:0,pStop?1:0,pSetDev?1:0,pDtor?1:0);
    gInitMsg = std::string("mod=") + m.path + buf;
    if(!ctorName.empty()) gInitMsg += "\nctor=" + ctorName;
    // لو لم نجد الباني: اطبع كل بواني AudioRecord ودوال set المتاحة فعلاً
    if(!pCtor){
        std::string d; dumpSyms(s, "11AudioRecordC", d, 10);
        gInitMsg += "\n--بواني متاحة--\n" + d;
        std::string d2; dumpSyms(s, "11AudioRecord3set", d2, 6);
        gInitMsg += "--set متاحة--\n" + d2;
    }
    LOGI("%s", gInitMsg.c_str());
    return env->NewStringUTF(gInitMsg.c_str());
}

// محاولة واحدة: تُرجع أعلى صوت (peak)، أو -1 لا رموز، أو -2 انهيار
static int attempt(int source, int sampleRate, int deviceId, std::string& detail){
    if(!pCtor||!pStart||!pRead||!pStop){ detail="no-symbols"; return -1; }

    const size_t OBJ = 4096;   // تخصيص زائد حتى لو كان الحجم الحقيقي أصغر
    void* ar = calloc(1, OBJ);
    void* attr = calloc(1, 512);
    *((int32_t*)((char*)attr+0)) = (int32_t)getuid();   // uid
    *((int32_t*)((char*)attr+4)) = (int32_t)getpid();   // pid

    // wp<IAudioRecordCallback> فارغ (كلا المؤشرين صفر) = بدون كولباك، قراءة متزامنة
    char wpbuf[16]; memset(wpbuf, 0, sizeof(wpbuf));

    int peak = -2;
    installGuards();
    gGuard = 1;
    if(sigsetjmp(gJmp,1)==0){
        pCtor(ar, source, (uint32_t)sampleRate, AUDIO_FORMAT_PCM_16_BIT, AUDIO_CHANNEL_IN_MONO,
              attr, 0, wpbuf, 0, AUDIO_SESSION_ALLOCATE, TRANSFER_SYNC,
              AUDIO_INPUT_FLAG_NONE, nullptr, AUDIO_PORT_HANDLE_NONE, MIC_DIR_UNSPEC, 0.0f);
        int ic = pInit ? pInit(ar) : 0;
        if(ic != 0){
            detail = "initCheck=" + std::to_string(ic);
            peak = -3;
        } else {
            if(deviceId>0 && pSetDev) pSetDev(ar, deviceId);
            int st = pStart(ar, 0, 0);
            const int FR = 1600;            // 100ms @16k
            short pcm[FR];
            int maxA = 0;
            for(int k=0;k<6;k++){           // ~600ms
                ssize_t n = pRead(ar, pcm, sizeof(pcm), true);
                if(n>0){ int cnt=n/2; for(int j=0;j<cnt;j++){ int a=pcm[j]<0?-pcm[j]:pcm[j]; if(a>maxA)maxA=a; } }
            }
            pStop(ar);
            peak = maxA;
            detail = "start=" + std::to_string(st) + " peak=" + std::to_string(maxA);
        }
    } else {
        detail = "CRASH";
        peak = -2;
    }
    gGuard = 0;

    // هدم محمي
    gGuard = 1;
    if(sigsetjmp(gJmp,1)==0){ if(pDtor) pDtor(ar); }
    gGuard = 0;
    removeGuards();

    free(ar); free(attr);
    return peak;
}

extern "C" JNIEXPORT jstring JNICALL
Java_ly_emad_sada_NativeProbe_sweep(JNIEnv* env, jclass, jintArray devIds){
    if(!gLib) return env->NewStringUTF("init-first");

    std::vector<int> devs;
    if(devIds){
        jsize n = env->GetArrayLength(devIds);
        jint* p = env->GetIntArrayElements(devIds, nullptr);
        for(int i=0;i<n && i<8;i++) devs.push_back(p[i]);
        env->ReleaseIntArrayElements(devIds, p, 0);
    }

    int sources[]      = {4,3,2,7,6,1};
    const char* names[]= {"VOICE_CALL","VOICE_DOWNLINK","VOICE_UPLINK","VOICE_COMM","VOICE_RECOG","MIC"};
    std::string rep;
    char line[200];

    // المرحلة أ: توجيه افتراضي، كل المصادر
    for(int i=0;i<6;i++){
        std::string d; attempt(sources[i],16000,0,d);
        snprintf(line,sizeof(line),"A  %-14s dev=0     %s\n", names[i], d.c_str());
        rep += line; LOGI("%s", line);
    }
    // المرحلة ب: مصادر المكالمة × كل جهاز إدخال (توجيه قسري)
    int callSrc[]={4,3,2}; const char* cn[]={"VOICE_CALL","VOICE_DOWNLINK","VOICE_UPLINK"};
    for(size_t di=0; di<devs.size(); di++){
        for(int i=0;i<3;i++){
            std::string d; attempt(callSrc[i],16000,devs[di],d);
            snprintf(line,sizeof(line),"B  %-14s dev=%-5d %s\n", cn[i], devs[di], d.c_str());
            rep += line; LOGI("%s", line);
        }
    }
    return env->NewStringUTF(rep.c_str());
}

// ============ التسجيل الأصلي الكامل (v0.78) ============
static volatile sig_atomic_t gRecStop = 0;

static void writeWavHeader(FILE* f, int sampleRate, int channels, int bits){
    unsigned char h[44]; memset(h, 0, 44);
    memcpy(h, "RIFF", 4); memcpy(h+8, "WAVE", 4); memcpy(h+12, "fmt ", 4);
    *(uint32_t*)(h+16) = 16; *(uint16_t*)(h+20) = 1; *(uint16_t*)(h+22) = channels;
    *(uint32_t*)(h+24) = sampleRate;
    *(uint32_t*)(h+28) = sampleRate*channels*bits/8;
    *(uint16_t*)(h+32) = channels*bits/8; *(uint16_t*)(h+34) = bits;
    memcpy(h+36, "data", 4);
    fwrite(h, 1, 44, f);
}
static void patchWavSizes(FILE* f, uint32_t dataBytes){
    uint32_t riff = 36 + dataBytes;
    fseek(f, 4, SEEK_SET);  fwrite(&riff, 4, 1, f);
    fseek(f, 40, SEEK_SET); fwrite(&dataBytes, 4, 1, f);
}
// يبني AudioRecord ويشغّله ويرجّع مؤشر الكائن (يجب أن يُستدعى داخل حارس)
static void* openAR(int source, int sampleRate, int deviceId){
    void* ar = calloc(1, 4096);
    void* attr = calloc(1, 512);
    *((int32_t*)((char*)attr+0)) = (int32_t)getuid();
    *((int32_t*)((char*)attr+4)) = (int32_t)getpid();
    char wpbuf[16]; memset(wpbuf, 0, sizeof(wpbuf));
    pCtor(ar, source, (uint32_t)sampleRate, AUDIO_FORMAT_PCM_16_BIT, AUDIO_CHANNEL_IN_MONO,
          attr, 0, wpbuf, 0, AUDIO_SESSION_ALLOCATE, TRANSFER_SYNC,
          AUDIO_INPUT_FLAG_NONE, nullptr, AUDIO_PORT_HANDLE_NONE, MIC_DIR_UNSPEC, 0.0f);
    if(deviceId>0 && pSetDev) pSetDev(ar, deviceId);
    pStart(ar, 0, 0);
    free(attr);
    return ar;
}

extern "C" JNIEXPORT void JNICALL
Java_ly_emad_sada_NativeProbe_stopRecord(JNIEnv*, jclass){ gRecStop = 1; }

// يختار أول مصدر يعطي صوتاً ثم يسجّل باقي المكالمة إلى ملف WAV حتى stopRecord
extern "C" JNIEXPORT jstring JNICALL
Java_ly_emad_sada_NativeProbe_recordCall(JNIEnv* env, jclass, jstring jpath, jint sampleRate){
    if(!gLib || !pCtor || !pStart || !pRead || !pStop)
        return env->NewStringUTF("not-ready (رموز ناقصة)");
    const char* cpath = env->GetStringUTFChars(jpath, nullptr);
    std::string spath = cpath ? cpath : "";
    env->ReleaseStringUTFChars(jpath, cpath);
    gRecStop = 0;

    const int SR = sampleRate > 0 ? sampleRate : 16000;
    const int THRESH = 200;
    int sources[]      = {4, 7, 6, 1};
    const char* names[]= {"VOICE_CALL","VOICE_COMM","VOICE_RECOG","MIC"};

    void* ar = nullptr; int chosen = -1; int probePeak = 0;
    installGuards();

    // 1) اختر أول مصدر يلتقط صوتاً فعلياً (≈1ث لكل مصدر)
    for(int i=0; i<4 && chosen<0; i++){
        gGuard = 1;
        if(sigsetjmp(gJmp,1)==0){
            void* a = openAR(sources[i], SR, 0);
            short pcm[1600]; int maxA = 0;
            for(int k=0;k<10;k++){
                ssize_t n = pRead(a, pcm, sizeof(pcm), true);
                if(n>0){ int c=n/2; for(int j=0;j<c;j++){ int v=pcm[j]<0?-pcm[j]:pcm[j]; if(v>maxA)maxA=v; } }
            }
            if(maxA >= THRESH){ ar=a; chosen=i; probePeak=maxA; }
            else { pStop(a); if(pDtor) pDtor(a); free(a); }
        }
        gGuard = 0;
    }

    if(chosen < 0){
        removeGuards();
        return env->NewStringUTF("blocked: كل المصادر صامتة (peak<200) — الجهاز يمنع الالتقاط الأصلي");
    }

    // 2) سجّل باقي المكالمة بالمصدر الفائز
    FILE* wf = fopen(spath.c_str(), "wb");
    uint32_t dataBytes = 0; int recMax = probePeak;
    if(wf){
        writeWavHeader(wf, SR, 1, 16);
        gGuard = 1;
        if(sigsetjmp(gJmp,1)==0){
            short pcm[1600];
            while(!gRecStop){
                ssize_t n = pRead(ar, pcm, sizeof(pcm), true);
                if(n>0){
                    fwrite(pcm, 1, n, wf); dataBytes += (uint32_t)n;
                    int c=n/2; for(int j=0;j<c;j++){ int v=pcm[j]<0?-pcm[j]:pcm[j]; if(v>recMax)recMax=v; }
                } else if(n < 0){ break; }
            }
        }
        gGuard = 0;
        patchWavSizes(wf, dataBytes);
        fclose(wf);
    }
    // 3) إغلاق محمي
    gGuard = 1;
    if(sigsetjmp(gJmp,1)==0){ pStop(ar); if(pDtor) pDtor(ar); }
    gGuard = 0;
    free(ar);
    removeGuards();

    char buf[220];
    snprintf(buf, sizeof(buf), "ok مصدر=%s peak=%d بايت=%u", names[chosen], recMax, dataBytes);
    LOGI("%s", buf);
    return env->NewStringUTF(buf);
}
