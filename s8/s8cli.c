/* المختبر: نفس s8core.c اللي في التطبيق.
   s8cli in.pcm rate flags gate fms maxbw complexity target_bps out.ogg out.pkts dsp_out.pcm */
#include <stdio.h>
#include <stdlib.h>
#include "s8core.h"
int main(int c, char **v) {
  if (c < 12) { fprintf(stderr, "usage\n"); return 1; }
  int rate = atoi(v[2]), flags = atoi(v[3]); float gate = atof(v[4]);
  S8Opts o = { rate, atoi(v[5]), atoi(v[6]), flags, atoi(v[7]), NULL, 0 };
  int target = atoi(v[8]);
  FILE *f = fopen(v[1], "rb"); fseek(f, 0, SEEK_END); long sz = ftell(f); fseek(f, 0, SEEK_SET);
  int n = sz / 2; short *s = malloc(sz); if (fread(s, 2, n, f) != (size_t) n) return 3; fclose(f);
  int nnm = 0; unsigned char *nm = (flags & S8_AUTOBW) ? s8_narrow(s, n, rate, &nnm) : NULL; // على الصوت الأصلي قبل الرفع
  s8_dsp(s, n, rate, flags);
  FILE *d = fopen(v[11], "wb"); fwrite(s, 2, n, d); fclose(d);
  int maxn = n / (rate / 50) + 1; unsigned char *sp = calloc(maxn, 1);
  int nsp = s8_speech(s, n, rate, sp, maxn);
  o.nm = nm; o.nnm = nnm;
  int nc = 0; for (int i = 0; i < nnm; i++) nc += nm[i];
  s8_gate(s, n, rate, sp, nsp, gate);
  S8Buf og = {0}, pk = {0};
  int best = s8_encode(s, n, sp, nsp, &o, target, &og, &pk);
  FILE *a = fopen(v[9], "wb"); fwrite(og.d, 1, og.n, a); fclose(a);
  FILE *b = fopen(v[10], "wb"); fwrite(pk.d, 1, pk.n, b); fclose(b);
  int k = 0; for (int i = 0; i < nsp; i++) k += sp[i];
  printf("%d %zu %.3f %.3f %.3f\n", best, og.n, og.n * 8.0 / ((double) n / rate) / 1000.0, nsp ? (double) k / nsp : 0, nnm ? (double) nc / nnm : 0);
  return best > 0 ? 0 : 2;
}
