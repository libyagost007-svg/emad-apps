/* فك ملف الحزم بأي معدل (16 أو 48 كيلو) مع التحسين العصبي حسب complexity، وتوسيع النطاق BWE لو المكتبة فيها.
   sada8dec2 in.pkts out.pcm frame_ms dec_complexity rate bwe */
#include <stdio.h>
#include <stdlib.h>
#include <opus.h>
int main(int c,char**v){FILE*in=fopen(v[1],"rb");FILE*o=fopen(v[2],"wb");int fms=atoi(v[3]);int dc=atoi(v[4]);int rate=atoi(v[5]);int bwe=atoi(v[6]);int err;
 OpusDecoder*d=opus_decoder_create(rate,1,&err);if(err){fprintf(stderr,"create %d\n",err);return 3;}
 int r=opus_decoder_ctl(d,OPUS_SET_COMPLEXITY(dc));fprintf(stderr,"complexity %d -> %d\n",dc,r);
#ifdef BWE_CTL
 if(bwe){r=opus_decoder_ctl(d,BWE_CTL(1));fprintf(stderr,"bwe ctl -> %d\n",r);}
#else
 if(bwe){fprintf(stderr,"no BWE in this libopus\n");return 4;}
#endif
 short*pcm=malloc(sizeof(short)*rate/1000*120);unsigned short L;unsigned char b[1500];
 while(fread(&L,2,1,in)==1){fread(b,1,L,in);int n=opus_decode(d,b,L,pcm,rate/1000*fms,0);if(n<0){fprintf(stderr,"dec err %d\n",n);return 2;}fwrite(pcm,2,n,o);}
 fclose(o);printf("%s\n",opus_get_version_string());return 0;}
