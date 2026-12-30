"""Puts start screen C (white) into the firmware files of a Y1, in place of the pictures it came with.

    python firmware.py <folder with logo.bin and system.img> <output folder>

logo.bin   : pictures 0 and 38 (first logo, and the kernel's copy of it); every other picture is kept as it is.
system.img : media/bootanimation.zip and media/images/boot_logo. The new files have exactly the size of the old ones
             and go over their blocks, so not one byte of the file system around them changes.

It only writes to the output folder, never to a player. Tried with the files of Better-Y v1.2.1 only, on one Type A Y1.
Keep the original logo.bin and system.img: they are the way back. No firmware file is in this repository.
"""
import io, os, shutil, struct, sys, zipfile, zlib
from PIL import Image
from draw import BLANC, c, frame
from ext4 import Ext4
FPS, DRAW, HOLD = 20, 50, 6                       # the ring takes 2.5 s, after a short rest on the dot

def rgb565(im):
    return b''.join(struct.pack('<H', (r >> 3) << 11 | (g >> 2) << 5 | b >> 3) for r, g, b in im.convert('RGB').getdata())

def packed_pictures(logo):
    size = struct.unpack_from('<I', logo, 4)[0]; d = logo[512:512 + size]
    n, total = struct.unpack_from('<II', d); off = struct.unpack_from('<%dI' % n, d, 8)
    return [d[a:z] for a, z in zip(off, off[1:] + (total,))]

def logo_bin(old, packed):                        # the pictures that stay go back in as the very same bytes
    at = 8 + 4 * len(packed); off = []
    for p in packed: off.append(at); at += len(p)
    d = struct.pack('<II', len(packed), at) + struct.pack('<%dI' % len(packed), *off) + b''.join(packed)
    new = old[:4] + struct.pack('<I', len(d)) + old[8:512] + d
    was = 512 + struct.unpack_from('<I', old, 4)[0]
    assert len(new) <= was
    return new + b'\0' * (was - len(new)) + old[was:]

def animation(size):
    def jpg(t):
        o = io.BytesIO(); frame(BLANC, c(t)).save(o, 'JPEG', quality=95, subsampling=2); return o.getvalue()
    files = [('desc.txt', b'480 360 %d\np 1 0 part0\np 0 0 part1\n' % FPS)]
    steps = [0] * HOLD + [k / DRAW for k in range(1, DRAW + 1)]
    files += [('part0/platine_%05d.jpg' % k, jpg(t)) for k, t in enumerate(steps)] + [('part1/platine_%05d.jpg' % len(steps), jpg(1))]
    def pack(pad):
        o = io.BytesIO()
        with zipfile.ZipFile(o, 'w', zipfile.ZIP_STORED) as z:
            for name, data in files + [('padding.bin', b'\0' * pad)]: z.writestr(zipfile.ZipInfo(name, (2026, 12, 28, 0, 0, 0)), data)
        return o.getvalue()
    return pack(size - len(pack(0)))

if __name__ == '__main__':
    src, out = sys.argv[1:3]; os.makedirs(out, exist_ok=True)
    old = open(os.path.join(src, 'logo.bin'), 'rb').read(); pics = packed_pictures(old)
    assert logo_bin(old, pics) == old, 'the original does not come back byte for byte: format not understood'
    dot = rgb565(frame(BLANC, c(0))); assert pics[0] == pics[38] and len(dot) == len(zlib.decompress(pics[0]))
    pics[0] = pics[38] = zlib.compress(dot, 9)
    open(os.path.join(out, 'logo.bin'), 'wb').write(logo_bin(old, pics))
    img = os.path.join(out, 'system.img'); shutil.copyfile(os.path.join(src, 'system.img'), img)
    with open(img, 'r+b') as f:
        e = Ext4(f)
        for path, make in (('media/bootanimation.zip', animation), ('media/images/boot_logo', lambda n: dot)):
            size, extents = e.info(e.find(path)); new = make(size); assert len(new) == size
            for block, disk, count in extents:
                part = new[block * e.bs:(block + count) * e.bs]; f.seek(disk * e.bs); f.write(part)
            f.flush(); assert e.data(e.find(path)) == new; print(path, size, 'bytes, replaced in place')
