import sys, io, json, contextlib
sys.path.insert(0, sys.argv[1])
import yt_dlp
out = sys.__stdout__
def run(args):
    o, e, code = io.StringIO(), io.StringIO(), 0
    try:
        with contextlib.redirect_stdout(o), contextlib.redirect_stderr(e):
            yt_dlp.main(args)
    except SystemExit as x:
        code = x.code if isinstance(x.code, int) else (0 if x.code is None else 1)
    except BaseException as x:
        code = 1; e.write(repr(x))
    return {"code": code, "out": o.getvalue(), "err": e.getvalue()}
run(["--version"])
out.write("READY\n"); out.flush()
while True:
    line = sys.stdin.readline()
    if not line: break
    out.write(json.dumps(run(json.loads(line))) + "\n"); out.flush()
