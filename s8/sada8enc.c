/* صدى 8: مرمّز Opus بمعدل متغير حسب الكلام. يكتب Ogg Opus عادي (يشتغل في أي مشغل) + ملف حزم للفك المحسّن.
   الاستعمال: sada8enc in.pcm(16k mono s16) out.ogg out.pkts schedule.txt frame_ms maxbw(nb|mb|wb) dtx(0|1) [fixed_bps]
   schedule.txt: سطر لكل 20 مل: 1 كلام / 0 سكوت. سرعة الكلام وسرعة السكوت من الوسيطين الأخيرين. */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <opus.h>
static unsigned crc_t[256];
static void crc_init(void){for(unsigned i=0;i<256;i++){unsigned r=i<<24;for(int j=0;j<8;j++)r=(r&0x80000000u)?(r<<1)^0x04c11db7u:(r<<1);crc_t[i]=r;}}
static unsigned crc(const unsigned char*b,int n){unsigned c=0;for(int i=0;i<n;i++)c=(c<<8)^crc_t[((c>>24)^b[i])&0xff];return c;}
static FILE*og;static int seq=0;static unsigned serial=0x53616461;
static void page(int type,long long gran,unsigned char**pk,int*len,int n){
  unsigned char lac[255];int nl=0,body=0;
  for(int i=0;i<n;i++){int l=len[i];while(l>=255){lac[nl++]=255;l-=255;}lac[nl++]=l;body+=len[i];}
  int hl=27+nl;unsigned char*h=calloc(hl+body,1);memcpy(h,"OggS",4);h[5]=type;
  for(int i=0;i<8;i++)h[6+i]=(gran>>(8*i))&0xff;for(int i=0;i<4;i++)h[14+i]=(serial>>(8*i))&0xff;for(int i=0;i<4;i++)h[18+i]=(seq>>(8*i))&0xff;
  h[26]=nl;memcpy(h+27,lac,nl);int o=hl;for(int i=0;i<n;i++){memcpy(h+o,pk[i],len[i]);o+=len[i];}
  unsigned c=crc(h,hl+body);for(int i=0;i<4;i++)h[22+i]=(c>>(8*i))&0xff;fwrite(h,1,hl+body,og);free(h);seq++;}
int main(int argc,char**argv){
  if(argc<10){fprintf(stderr,"usage\n");return 1;}
  crc_init();
  FILE*in=fopen(argv[1],"rb");og=fopen(argv[2],"wb");FILE*pf=fopen(argv[3],"wb");FILE*sc=fopen(argv[4],"r");
  int fms=atoi(argv[5]);const char*bw=argv[6];int dtx=atoi(argv[7]);int sp_bps=atoi(argv[8]);int si_bps=atoi(argv[9]);
  int err;OpusEncoder*e=opus_encoder_create(16000,1,OPUS_APPLICATION_VOIP,&err);
  opus_encoder_ctl(e,OPUS_SET_COMPLEXITY(10));opus_encoder_ctl(e,OPUS_SET_VBR(1));opus_encoder_ctl(e,OPUS_SET_SIGNAL(OPUS_SIGNAL_VOICE));
  opus_encoder_ctl(e,OPUS_SET_DTX(dtx));
  opus_encoder_ctl(e,OPUS_SET_MAX_BANDWIDTH(!strcmp(bw,"nb")?OPUS_BANDWIDTH_NARROWBAND:!strcmp(bw,"mb")?OPUS_BANDWIDTH_MEDIUMBAND:OPUS_BANDWIDTH_WIDEBAND));
  int look;opus_encoder_ctl(e,OPUS_GET_LOOKAHEAD(&look));
  unsigned char head[19];memcpy(head,"OpusHead",8);head[8]=1;head[9]=1;int ps=look*3;head[10]=ps&0xff;head[11]=ps>>8;
  unsigned rate=16000;for(int i=0;i<4;i++)head[12+i]=(rate>>(8*i))&0xff;head[16]=0;head[17]=0;head[18]=0;
  unsigned char tags[8+4+4+4]; memcpy(tags,"OpusTags",8); const char*v="Sada8";
  unsigned char tg[64];int tl=0;memcpy(tg,"OpusTags",8);tl=8;int vl=strlen(v);tg[tl++]=vl;tg[tl++]=0;tg[tl++]=0;tg[tl++]=0;memcpy(tg+tl,v,vl);tl+=vl;tg[tl++]=0;tg[tl++]=0;tg[tl++]=0;tg[tl++]=0;
  unsigned char*p0[1]={head};int l0[1]={19};page(2,0,p0,l0,1);unsigned char*p1[1]={tg};int l1[1]={tl};page(0,0,p1,l1,1);
  int n=16*fms;short*buf=malloc(n*2);unsigned char*pk[64];int pl[64];int np=0;long long gran=0;int lacing=0;
  long frames=0,bytes=0;
  while(1){
    size_t got=fread(buf,2,n,in);if(got==0)break;if(got<(size_t)n)memset(buf+got,0,(n-got)*2);
    int sp=0;for(int k=0;k<fms/20;k++){int x=0;if(fscanf(sc,"%d",&x)==1&&x)sp=1;}
    opus_encoder_ctl(e,OPUS_SET_BITRATE(sp?sp_bps:si_bps));
    unsigned char out[1500];int len=opus_encode(e,buf,n,out,1500);if(len<0){fprintf(stderr,"enc err %d\n",len);return 2;}
    unsigned short L=len;fwrite(&L,2,1,pf);fwrite(out,1,len,pf);
    bytes+=len;frames++;gran+=48*fms;
    int need=len/255+1;
    if(np>0&&(lacing+need>255||np>=50)){page(0,gran-48*fms,pk,pl,np);for(int i=0;i<np;i++)free(pk[i]);np=0;lacing=0;}
    pk[np]=malloc(len);memcpy(pk[np],out,len);pl[np]=len;np++;lacing+=need;
  }
  if(np>0){page(4,gran,pk,pl,np);for(int i=0;i<np;i++)free(pk[i]);}
  fclose(og);fclose(pf);printf("frames=%ld packet_bytes=%ld\n",frames,bytes);return 0;}
