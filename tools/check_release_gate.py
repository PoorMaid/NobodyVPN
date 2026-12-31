import os
import re
import subprocess
import sys
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

REQUIRED_DEX = [
    'rikka/shizuku/ShizukuProvider',
    'moe/shizuku/api/BinderContainer',
    'io/nekohasekai/sagernet/nobody/core/NbShizukuProvider',
    'io/nekohasekai/sagernet/nobody/core/NbPriv',
    'io/nekohasekai/sagernet/nobody/core/NbReflect',
    'io/nekohasekai/sagernet/nobody/core/NbSzDirect',
    'io/nekohasekai/sagernet/nobody/core/NbDzDirect',
    'io/nekohasekai/sagernet/nobody/core/NbAppOps',
    'io/nekohasekai/sagernet/nobody/core/NbDpm',
    'io/nekohasekai/sagernet/nobody/core/NbDeviceAdmin',
    'io/nekohasekai/sagernet/nobody/browser/BrowserStoreIcon',
    'io/nekohasekai/sagernet/nobody/core/NbTextGuard',
    'io/nekohasekai/sagernet/nobody/browser/BrowserCrashActivity',
    'io/nekohasekai/sagernet/nobody/browser/BrowserLinuxActivity',
    'io/nekohasekai/sagernet/nobody/core/NbLinuxTools',
    'io/nekohasekai/sagernet/nobody/core/NbShellHelp',
    'io/nekohasekai/sagernet/nobody/core/NbPermAsk',
    'io/nekohasekai/sagernet/nobody/core/NbLinuxLibs',
    'io/nekohasekai/sagernet/nobody/core/NbLinuxRepo',
    'io/nekohasekai/sagernet/nobody/core/NbTermInput',
    'io/nekohasekai/sagernet/nobody/core/NbElf',
    'io/nekohasekai/sagernet/nobody/browser/BrowserPermRule',
    'io/nekohasekai/sagernet/nobody/core/NbAppsScan',
    'io/nekohasekai/sagernet/nobody/core/NbMem',
    'io/nekohasekai/sagernet/nobody/core/NbErr',
    'io/nekohasekai/sagernet/nobody/NbBar',
    'io/nekohasekai/sagernet/nobody/browser/BrowserSave',
    'io/nekohasekai/sagernet/nobody/browser/NbDownloader',
    'io/nekohasekai/sagernet/nobody/core/NbStorage',
    'io/nekohasekai/sagernet/nobody/core/NbTarGz',
    'io/nekohasekai/sagernet/nobody/core/NbAppBatch',
    'io/nekohasekai/sagernet/nobody/core/NbTermSessions',
    'io/nekohasekai/sagernet/nobody/core/NbAppPerms',
    'io/nekohasekai/sagernet/nobody/core/NbDownloadNotify',
    'io/nekohasekai/sagernet/nobody/core/NbToolsBackup',
    'io/nekohasekai/sagernet/nobody/core/NbPools',
    'io/nekohasekai/sagernet/nobody/core/NbMain',
    'io/nekohasekai/sagernet/nobody/browser/BrowserStoreIcon',
    'io/nekohasekai/sagernet/nobody/browser/BrowserAppPermActivity',
    'io/nekohasekai/sagernet/nobody/browser/BrowserPermGrantActivity',
    'io/nekohasekai/sagernet/nobody/browser/BrowserDualActivity',
    'io/nekohasekai/sagernet/nobody/core/NbMemStats',
    'io/nekohasekai/sagernet/nobody/browser/BrowserMemoryActivity',
    'io/nekohasekai/sagernet/nobody/NbStoreBar',
    'io/nekohasekai/sagernet/nobody/core/NbSystemOps',
    'io/nekohasekai/sagernet/nobody/browser/BrowserSystemActivity',
    'io/nekohasekai/sagernet/nobody/core/NbAppStore',
    'io/nekohasekai/sagernet/nobody/browser/BrowserStoreActivity',
    'io/nekohasekai/sagernet/nobody/core/NbRemote',
    'io/nekohasekai/sagernet/nobody/core/NbRemoteFtp',
    'io/nekohasekai/sagernet/nobody/core/NbRemoteDav',
    'io/nekohasekai/sagernet/nobody/core/NbRemoteSftp',
    'io/nekohasekai/sagernet/nobody/core/NbRemoteSmb',
    'io/nekohasekai/sagernet/nobody/browser/BrowserRemoteActivity',
    'io/nekohasekai/sagernet/nobody/browser/BrowserRemoteEditActivity',
    'io/nekohasekai/sagernet/nobody/browser/BrowserFileScan',
    'io/nekohasekai/sagernet/nobody/browser/BrowserStorageActivity',
    'io/nekohasekai/sagernet/nobody/browser/BrowserSearchActivity',
    'io/nekohasekai/sagernet/nobody/core/NbToolsBackup',
    'io/nekohasekai/sagernet/nobody/core/NbPools',
    'io/nekohasekai/sagernet/nobody/core/NbMain',
    'io/nekohasekai/sagernet/nobody/browser/BrowserBackup',
    'io/nekohasekai/sagernet/SagerNet',
]

REQUIRED_LIBS = [
    'lib/arm64-v8a/libproot.so',
    'lib/arm64-v8a/libproot_loader.so',
    'lib/arm64-v8a/libproot_loader32.so',
    'lib/arm64-v8a/libtalloc.so',
    'lib/arm64-v8a/libandroid-shmem.so',
]


REQUIRED_ASSETS = [
    'assets/linuxlib/arm64/libtalloc.so.2',
    'assets/linuxlib/arm64/libandroid-shmem.so',
]

def fail(msg):
    print('GATE FAIL ' + msg)
    sys.exit(1)


def main():
    if len(sys.argv) < 2:
        fail('usage: check_release_gate.py <apk>')
    apk = sys.argv[1]
    if not os.path.isfile(apk):
        fail('apk 不存在 ' + apk)
    props = {}
    with open(os.path.join(ROOT, 'nb4a.properties'), encoding='utf-8') as f:
        for line in f:
            line = line.strip()
            if '=' in line and not line.startswith('#'):
                k, v = line.split('=', 1)
                props[k.strip()] = v.strip()
    version = props.get('VERSION_NAME', '')
    code = props.get('VERSION_CODE', '')

    z = zipfile.ZipFile(apk)
    names = z.namelist()
    dex = b''.join(z.read(n) for n in names if n.startswith('classes') and n.endswith('.dex'))

    for entry in REQUIRED_DEX:
        if dex.count(entry.encode()) == 0:
            fail('dex 缺类 ' + entry)
    print('OK dex required classes ' + str(len(REQUIRED_DEX)))

    for lib in REQUIRED_LIBS:
        if lib not in names:
            fail('缺 so ' + lib)
        if z.getinfo(lib).file_size <= 0:
            fail('so 为空 ' + lib)
    print('OK native libs ' + str(len(REQUIRED_LIBS)))

    for asset in REQUIRED_ASSETS:
        if asset not in names:
            fail('缺依赖库 ' + asset)
        if z.getinfo(asset).file_size <= 0:
            fail('依赖库为空 ' + asset)
    print('OK linux deps ' + str(len(REQUIRED_ASSETS)))

    if 'META-INF/CERT.RSA' not in names and 'META-INF/CERT.SF' not in names:
        fail('APK 未签名')
    print('OK signature')

    if version and ('-' + version + '-') not in os.path.basename(apk):
        fail('APK 文件名版本 ' + os.path.basename(apk) + ' 与 nb4a.properties 的 ' + version + ' 不一致')
    print('OK version ' + version + ' (' + code + ')')

    big = []
    src = os.path.join(ROOT, 'app', 'src', 'main', 'java')
    for base, dirs, files in os.walk(src):
        for name in files:
            if not name.endswith('.kt'):
                continue
            path = os.path.join(base, name)
            with open(path, encoding='utf-8', errors='ignore') as f:
                lines = sum(1 for _ in f)
            if lines >= 3000:
                big.append((lines, os.path.relpath(path, ROOT)))
    big.sort(reverse=True)
    print('DEBT 超大文件 ' + str(len(big)) + ' 个（仅提示，不阻断）')
    for lines, path in big:
        print('     %6d  %s' % (lines, path))

    checker = os.path.join(ROOT, 'tools', 'check_manifest_classes.py')
    r = subprocess.run([sys.executable, checker, apk], cwd=ROOT)
    if r.returncode != 0:
        fail('清单组件类校验未通过')
    print('GATE PASS ' + os.path.basename(apk))


main()