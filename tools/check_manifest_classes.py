import re, sys, zipfile

manifest = open('app/src/main/AndroidManifest.xml', encoding='utf-8').read()
apk = sys.argv[1]
skip = ('android.permission.', 'android.intent.', 'android.app.', 'android.hardware.', 'android.software.',
        'android.service.', 'android.support.', 'com.android.permission.', 'moe.shizuku.privileged.api',
        'com.rosan.dhizuku', 'com.hamondev.shevery', 'io.nekohasekai.sagernet.plugin.', 'moe.shizuku.manager.permission.')
names = set(re.findall(r'android:name="([^"]+)"', manifest))
targets = []
for n in names:
    if n.startswith('$') or n.startswith(skip):
        continue
    if n.startswith(('android.', 'androidx.')) and n not in ('androidx.core.content.FileProvider',):
        continue
    if re.search(r'[A-Z]', n) and '.' in n:
        targets.append(n)
z = zipfile.ZipFile(apk)
data = b''.join(z.read(n) for n in z.namelist() if n.startswith('classes') and n.endswith('.dex'))
missing = [c for c in sorted(set(targets)) if data.count(c.replace('.', '/').encode()) == 0]
print('checked', len(set(targets)), 'missing', len(missing))
for m in missing:
    print('MISSING', m)
sys.exit(1 if missing else 0)
