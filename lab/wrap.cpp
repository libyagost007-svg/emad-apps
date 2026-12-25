#include "scan.h"
#include <cstring>
extern "C" {
float t_detect(const uint8_t* i,int w,int h,float* q){Quad o; float s=sc_detect(i,w,h,w*4,o,true); memcpy(q,o.p,32); return s;}
void t_size(const float* q,int w,int h,int L,int* o){Quad k; memcpy(k.p,q,32); sc_outsize(k,w,h,L,false,o[0],o[1]);}
int t_warp(const uint8_t* i,int w,int h,const float* q,uint8_t* o,int ow,int oh){Quad k; memcpy(k.p,q,32); return sc_warp(i,w,h,w*4,k,o,ow,oh,ow*4);}
void t_clean(uint8_t* i,int w,int h,int m){sc_enhance(i,w,h,w*4,m);}
}
