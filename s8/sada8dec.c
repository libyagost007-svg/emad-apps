/* يفك ملف الحزم بمحرك Opus 1.5 مع التحسين العصبي (LACE/NoLACE) حسب complexity. sada8dec in.pkts out.pcm frame_ms dec_complexity */
#include <stdio.h>
#include <stdlib.h>
#include <opus.h>
int main(int c,char**v){FILE*in=fopen(v[1],"rb");FILE*o=fopen(v[2],"wb");int fms=atoi(v[3]);int dc=atoi(v[4]);int err;
 OpusDecoder*d=opus_decoder_create(16000,1,&err);opus_decoder_ctl(d,OPUS_SET_COMPLEXITY(dc));
 short pcm[16*120];unsigned short L;unsigned char b[1500];int first=1;int look=0;
 while(fread(&L,2,1,in)==1){fread(b,1,L,in);int n=opus_decode(d,b,L,pcm,16*fms,0);if(n<0){fprintf(stderr,"dec err %d\n",n);return 2;}fwrite(pcm,2,n,o);}
 fclose(o);return 0;}
