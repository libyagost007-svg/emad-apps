import sys, zipfile, struct
p=sys.argv[1]; z=zipfile.ZipFile(p); raw=open(p,'rb').read(); ok=True
libs=[i for i in z.infolist() if i.filename.startswith('lib/') and i.filename.endswith('.so')]
abis=sorted({i.filename.split('/')[1] for i in libs}); print('ABIs:',abis)
if 'arm64-v8a' not in abis: print('FAIL no arm64-v8a'); ok=False
for i in libs:
    d=z.read(i.filename); cls=d[4]; aligns=[]
    if cls==2:
        phoff=struct.unpack('<Q',d[0x20:0x28])[0]; phes,phn=struct.unpack('<HH',d[0x36:0x3a])
        aligns=[struct.unpack('<Q',d[phoff+k*phes+48:phoff+k*phes+56])[0] for k in range(phn) if struct.unpack('<I',d[phoff+k*phes:phoff+k*phes+4])[0]==1]
    h=i.header_offset; n,e=struct.unpack('<HH',raw[h+26:h+30]); off=h+30+n+e
    za=(off%16384==0) if i.compress_type==0 else None
    bad64 = cls==2 and any(a<16384 for a in aligns)
    if bad64 or za is False: ok=False
    print(i.filename, 'elf64' if cls==2 else 'elf32', aligns, 'stored' if i.compress_type==0 else 'deflated', {True:'zip16k',False:'ZIP-MISALIGNED',None:''}[za], 'BAD' if bad64 else '')
print('OK' if ok else 'PROBLEM')
