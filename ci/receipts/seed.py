# Fills the test Firestore: 205 invented accounts and 3 receipts beside them. usage: seed.py <manager uid>
import json, sys, urllib.request
B = "http://127.0.0.1:8080/v1/projects/legal-9ff40/databases/(default)/documents"; N = "projects/legal-9ff40/databases/(default)/documents/"
def w(path, fields): return {"update": {"name": N + path, "fields": fields}}
s = lambda x: {"stringValue": x}
tx = {"arrayValue": {"values": [{"mapValue": {"fields": {"id": s("t"), "amount": {"integerValue": "7"}}}}]}}
writes = [w("meta/admin", {"uid": s(sys.argv[1])})]
writes += [w("accounts/" + ("m%08d" % (i * 7919 % 99999989) if i % 2 else "A%d" % i), {"name": s("test %d" % i), "tx": tx}) for i in range(205)]
writes += [w("accounts/~r~A0~t~r%d~0" % i, {"name": s("x"), "tx": tx, "data": {"bytesValue": "AAAA"}}) for i in range(3)]
r = urllib.request.Request(B + ":commit", json.dumps({"writes": writes}).encode(), {"content-type": "application/json", "authorization": "Bearer owner"})
urllib.request.build_opener(urllib.request.ProxyHandler({})).open(r).read(); print("seeded", len(writes))
