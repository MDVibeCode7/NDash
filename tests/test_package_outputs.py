#!/usr/bin/env python3
"""Run the real packager without touching an existing build or release directory."""
import hashlib
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
APK = 'NDash-1.0.1.apk'
CHECKSUMS = 'NDash-1.0.1.sha256'
INNER = 'one.ndash-1.0.1-nemesis-package.zip'
USB = 'one.ndash-1.0.1-nemesis-usb.zip'
INPUTS = ('scripts/package.sh', 'scripts/toolchain.sh', 'ndash/src/main/AndroidManifest.xml',
          'ndash/packaging/NEMESIS.data', 'ndash/packaging/icon.png')


def check(apk):
    work = ROOT / 'build'
    work.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='package-output-test.', dir=work) as path:
        project = Path(path) / 'private test project'
        for name in INPUTS:
            target = project / name
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(ROOT / name, target)
        # Use a basename different from any published file: output names come from this source release.
        signed = project / 'input signed.apk'
        shutil.copyfile(apk, signed)
        output = project / 'build/bundles'
        output.mkdir(parents=True)
        previous = {f'NDash-0.3.{release}.{ext}': f'previous build {release} {ext}\n'.encode('ascii')
                    for release in (3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19) for ext in ('apk', 'sha256')}
        previous.update({f'NDash-{v}.{ext}': b'prior release' for v in ('0.4.0', '0.4.1', '0.4.2', '0.4.3', '0.4.4', '0.4.5', '0.4.6', '0.4.7', '0.4.8', '0.4.9', '0.4.10', '0.4.11', '0.4.12', '0.5.0', '0.5.1', '0.5.2', '0.5.3', '0.5.4', '0.5.5', '0.5.6', '0.5.7') for ext in ('apk', 'sha256')})
        for name, content in previous.items():
            (output / name).write_bytes(content)
        subprocess.run(['bash', 'scripts/package.sh', str(signed)], cwd=project, check=True)
        for name, expected in previous.items():
            assert (output / name).read_bytes() == expected, f'Packager overwrote earlier release: {name}'
        names = {APK, INNER, USB, CHECKSUMS, *previous}
        assert {p.name for p in output.iterdir()} == names, 'Wrong release output filenames'
        assert (output / APK).read_bytes() == apk.read_bytes(), 'Standalone must be the exact signed APK'
        expected = [f'{hashlib.sha256((output / name).read_bytes()).hexdigest()}  {name}'
                    for name in (APK, INNER, USB)]
        assert (output / CHECKSUMS).read_text(encoding='ascii').splitlines() == expected, 'Wrong checksum entries'
        with ZipFile(output / INNER) as z:
            assert sorted(z.namelist()) == ['NEMESIS.data', 'app/NDash.apk', 'icon.png']
            assert z.read('app/NDash.apk') == apk.read_bytes()
        with ZipFile(output / USB) as z:
            assert z.namelist() == ['NEMESIS.data', f'packages/{INNER}']
            assert z.read(f'packages/{INNER}') == (output / INNER).read_bytes()


if __name__ == '__main__':
    assert len(sys.argv) == 2, 'Usage: test_package_outputs.py /path/to/NDash-1.0.1.apk'
    check(Path(sys.argv[1]).resolve(strict=True))
    print('PASS: verified exact release filenames and checksums; previous build files untouched.')
