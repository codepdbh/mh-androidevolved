"""Read the ELF dynamic symbol table; do not load or execute the library."""
import struct,sys
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
def main():
    args=sys.argv[1:]
    if args not in ([],['--cmake'],['--cmake','armeabi-v7a']):raise SystemExit('invalid arguments')
    arm32=len(args)==2
    base=ROOT/('build/android-cmake-check' if args else 'build/android-native-check')
    path=(base/'armeabi-v7a' if arm32 else base)/'libmh_runtime.so'
    data=path.read_bytes()
    arch='ARM32' if arm32 else 'AArch64'
    elf_class,machine=(1,40) if arm32 else (2,183)
    if data[:6]!=b'\x7fELF'+bytes((elf_class,1)) or struct.unpack_from('<HH',data,16)!=(3,machine):
        raise SystemExit('expected Android '+arch+' ELF shared object')
    shoff=struct.unpack_from('<I' if arm32 else '<Q',data,32 if arm32 else 40)[0]
    entry,count=struct.unpack_from('<HH',data,46 if arm32 else 58)
    sections=[struct.unpack_from('<10I' if arm32 else '<IIQQQQIIQQ',data,shoff+i*entry) for i in range(count)]
    exported=set()
    for s in sections:
        if s[1]!=11:continue
        offset,size,link,entsize=s[4],s[5],s[6],s[9]
        if not entsize or link>=len(sections):raise SystemExit('invalid dynamic symbol table')
        strings=sections[link];names=data[strings[4]:strings[4]+strings[5]]
        for pos in range(offset,offset+size,entsize):
            if arm32:name,value,length,info,other,index=struct.unpack_from('<IIIBBH',data,pos)
            else:name,info,other,index,value,length=struct.unpack_from('<IBBHQQ',data,pos)
            if index==0 or not name or name>=len(names):continue
            end=names.find(b'\0',name)
            if end<0:raise SystemExit('invalid symbol name')
            exported.add(names[name:end].decode('utf-8','replace'))
    names={'Java_com_manhuntae_android_MainActivity_nativeGetRuntimeDiagnostic',
           'Java_com_manhuntae_android_MainActivity_nativeInspectKnownPe'}
    if not names.issubset(exported):raise SystemExit('expected JNI exports missing: '+str(sorted(names-exported)))
    print(arch+' ELF shared object contains both expected JNI exports')
if __name__=='__main__': main()
