"""Lets a stop reach the engine in the middle of its longest step, not only between steps. Run on the fetched v1.7.6 sources."""
import sys
f = sys.argv[1] + '/src/whisper.cpp'; s = open(f, encoding='utf-8').read()
head = 'static bool ggml_graph_compute_helper(\n      ggml_backend_sched_t   sched,'; call = '            fn_set_n_threads(backend, n_threads);\n        }\n'
assert s.count(head) == 1 and s.count(call) == 1, 'whisper.cpp changed, look at the patch again'
s = s.replace(head, 'extern "C" bool laqta_stop(void *);\n' + head).replace(call, call + '        auto * fn_stop = (ggml_backend_set_abort_callback_t) ggml_backend_reg_get_proc_address(reg, "ggml_backend_set_abort_callback");\n        if (fn_stop) fn_stop(backend, laqta_stop, nullptr);\n')
open(f, 'w', encoding='utf-8').write(s); print('patched')
