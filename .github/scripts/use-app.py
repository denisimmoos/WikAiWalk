"""Installs the small app on a running emulator, goes through the first start, opens the main pages, taps at random."""
import re, subprocess, sys, time
import xml.etree.ElementTree as E
APP = 'app.wikaiwalk'
def adb(*a, ok=True):
    r = subprocess.run(['adb', *a], capture_output=True, text=True, errors='replace')
    if r.returncode and a[0] == 'logcat':  # now and then adb breaks off while it reads the log
        time.sleep(3); r = subprocess.run(['adb', *a], capture_output=True, text=True, errors='replace')
    if ok and r.returncode:
        time.sleep(5)
        log = subprocess.run(['adb', 'logcat', '-d', '-b', 'all'], capture_output=True, text=True, errors='replace').stdout.splitlines()
        print('uptime', subprocess.run(['adb', 'shell', 'uptime; pidof system_server; getprop sys.boot_completed; free -m'], capture_output=True, text=True).stdout)
        subprocess.run(['adb', 'wait-for-device']); time.sleep(20)
        for tag in ('system_server_crash', 'system_server_native_crash', 'system_server_watchdog', 'system_server_anr', 'SYSTEM_TOMBSTONE'):
            d = subprocess.run(['adb', 'shell', 'dumpsys', 'dropbox', '--print', tag], capture_output=True, text=True, errors='replace').stdout
            print('DROPBOX', tag, len(d))
            if 'watchdog' in tag:
                sub = re.search(r'Subject:.*', d); print(sub and sub.group())
                blocks = re.split(r'\n(?=")', d)
                for k in ('"android.fg"', '"main"', '"android.display"', '"android.ui"'):
                    for b in [b for b in blocks if b.startswith(k)][:2]: print(b[:3500])
                for b in [b for b in blocks if 'Blocked' in b.split('\n')[0]][:6]: print(b[:1800])
                print(d[d.find('CriticalEventLog'):][:1500])
        crash = subprocess.run(['adb', 'logcat', '-d', '-b', 'crash'], capture_output=True, text=True, errors='replace').stdout.splitlines()
        print('CRASHBUFFER'); print('\n'.join(crash[:80]))
        sys.exit(f'adb {a} failed: {r.stdout} {r.stderr}')
    return r.stdout
def why_gone():
    # Did Android end the app, or did Android itself start again?
    print('UPTIME', adb('shell', 'uptime; getprop sys.boot_completed; pidof system_server; free -m', ok=False))
    adb('wait-for-device'); time.sleep(25)
    print('EXIT', adb('shell', 'dumpsys', 'activity', 'exit-info', APP, ok=False)[:3000])
    for tag in ('system_server_crash', 'system_server_native_crash', 'system_server_watchdog', 'data_app_crash', 'data_app_native_crash', 'data_app_anr', 'SYSTEM_TOMBSTONE', 'SYSTEM_RESTART'):
        d = adb('shell', 'dumpsys', 'dropbox', '--print', tag, ok=False); print('DROPBOX', tag, len(d)); print(d[:2500] if len(d) > 300 else '')
    log = adb('logcat', '-d', '-b', 'all', ok=False).splitlines()
    print('\n'.join(l for l in log if re.search(r'lowmemorykiller|am_kill|am_proc_died|am_crash|Killing|watchdog|WATCHDOG|FATAL|sysui_|boot_progress_start', l) )[-6000:])
def nodes():
    for _ in range(8):
        adb('shell', 'rm -f /sdcard/w.xml; uiautomator dump /sdcard/w.xml', ok=False)
        t = adb('exec-out', 'cat', '/sdcard/w.xml', ok=False)
        if t.startswith('<?xml'):
            try: return list(E.fromstring(t.encode()).iter('node'))
            except E.ParseError: pass
        time.sleep(2)
    return []
def label(n): return (n.get('text') or n.get('content-desc') or '').strip()
def texts(ns): return [label(n) for n in ns if label(n)]
def tap(ns, want):
    for n in ns:
        if want in (n.get('text'), n.get('content-desc')):
            x1, y1, x2, y2 = map(int, re.findall(r'-?\d+', n.get('bounds')))
            adb('shell', 'input', 'tap', str((x1+x2)//2), str((y1+y2)//2)); time.sleep(2); return True
    return False
def check(where):
    log = adb('logcat', '-d', '-b', 'crash')
    bad = [l for l in log.splitlines() if APP in l]
    anr = [l for l in adb('logcat', '-d').splitlines() if f'ANR in {APP}' in l]
    if bad or anr:
        all_ = adb('logcat', '-d').splitlines()
        for i, l in enumerate(all_):
            if f'ANR in {APP}' in l and 'Manager' in l: print('\n'.join(all_[i:i+30]))
        adb('root', ok=False); time.sleep(4)
        for f in adb('shell', 'ls', '/data/anr', ok=False).split():
            t = adb('shell', 'cat', '/data/anr/' + f, ok=False)
            for part in t.split('----- pid ')[1:]:
                if f'Cmd line: {APP}' in part:
                    print('TRACE', f)
                    blocks = re.split(r'\n(?=")', part)
                    for b in blocks:
                        if b.startswith('"main"'): print(b[:5000])
                    for b in blocks:
                        if re.match(r'"(MapRenderer|GLThread|TextureViewRend|RenderThread)', b) or ('wikaiwalk' in b and 'state=S' not in b and not b.startswith('"main"')): print(b[:1500])
        print(log[-6000:]); print('\n'.join(anr)); sys.exit(f'FAILED: crash or hang after: {where}')
    if not adb('shell', 'pidof', APP, ok=False).strip(): why_gone(); sys.exit(f'FAILED: app not running after: {where}')
    print('OK', where, flush=True)
print('Android', adb('shell', 'getprop', 'ro.build.version.release').strip(), 'API', adb('shell', 'getprop', 'ro.build.version.sdk').strip())
time.sleep(20)
OLD = sys.argv[3] if len(sys.argv) > 3 else None
print(adb('install', '-r', '-g', OLD or sys.argv[1]))
def version(): return re.findall(r'versionName=\S+', adb('shell', 'dumpsys', 'package', APP))[:1]
print('installed', version())
adb('shell', 'settings put global window_animation_scale 0; settings put global transition_animation_scale 0')

adb('emu', 'geo', 'fix', '-1.9821', '43.3172')
adb('logcat', '-b', 'all', '-c', ok=False)
adb('shell', 'am', 'start', '-W', '-n', f'{APP}/.MainActivity')
time.sleep(8); check('first start')
age = 'I am at least 18 years old and of legal age where I live.'
main = False
for step in range(25):
    ns = nodes(); t = texts(ns); print(step, t[:14], flush=True)
    if 'Global settings' in t: main = True; break
    if age in t and not globals().get('agreed'): agreed = tap(ns, age); continue
    for w in ('Open the map', 'Skip', 'Continue', 'OK', 'Wait', 'Allow', 'While using the app', 'Not now', 'Close'):
        if tap(ns, w): break
    else:
        adb('shell', 'input', 'swipe', '250', '850', '250', '350'); time.sleep(1)
if not main: print('SCREEN', adb('shell', 'wm size; wm density; dumpsys input | grep -iE "viewport|orientedRange|XScale|YScale|SurfaceWidth"', ok=False), [(label(n)[:20], n.get('bounds')) for n in nodes() if label(n)]); sys.exit('FAILED: the map page was not reached')
check('guided start, map page')
if OLD:
    print(adb('install', '-r', sys.argv[1])); print('updated to', version())
    adb('shell', 'am', 'start', '-W', '-n', f'{APP}/.MainActivity'); time.sleep(8); check('start after the update')
    for _ in range(6):
        t = texts(nodes()); print('after the update:', t[:14])
        if 'Global settings' in t: break
        time.sleep(3)
    else: sys.exit('FAILED: after the update the map page did not come back')
    if age in t or 'Welcome to WikAiWalk' in t: sys.exit('FAILED: the update forgot the first start')
    check('update kept the first start')
found = None
for _ in range(8):
    adb('emu', 'geo', 'fix', '-1.9821', '43.3172'); time.sleep(4); ns = nodes()
    found = next((label(n) for n in ns if re.search(r'\b\d+ (m|km|ft|mi),', label(n))), None)
    if found: break
print('map page:', texts(ns)[:40]); print('place:', found)
if found and tap(ns, found):
    time.sleep(4); ns = nodes(); print('card:', texts(ns)[:20]); check('place card')
    if tap(ns, 'Listen'):
        time.sleep(12); print('playing:', texts(nodes())[:20])
        print('services:', re.findall(r'ServiceRecord\{[^}]*' + APP + r'[^}]*\}', adb('shell', 'dumpsys', 'activity', 'services', APP)), 'foreground:', adb('shell', 'dumpsys', 'activity', 'services', APP).count('isForeground=true'))
        check('Listen')
    else: print('not on the page: Listen')
for page in ('The country, toilets, pharmacies and more', 'Global settings', 'Profiles', 'Your places'):
    ns = nodes()
    if tap(ns, page):
        time.sleep(3); print(page, '->', texts(nodes())[:12]); check(page)
        for inner in {'The country, toilets, pharmacies and more': ['About the country'], 'Global settings': ['Currency', 'Country info']}.get(page, []):
            for _ in range(5):
                ns = nodes()
                if tap(ns, inner): time.sleep(6); print(inner, '->', texts(nodes())[:25]); check(inner); break
                if page != 'Global settings': break
                adb('shell', 'input', 'swipe', '250', '900', '250', '500'); time.sleep(1)
            else: print('not on the page:', inner)
            if page == 'Global settings': adb('shell', 'input', 'keyevent', '4'); time.sleep(2)
        adb('shell', 'input', 'keyevent', '4'); time.sleep(2)
        if not adb('shell', 'pidof', APP, ok=False).strip() or 'Global settings' not in texts(nodes()):
            adb('shell', 'am', 'start', '-n', f'{APP}/.MainActivity'); time.sleep(4)
    else: print('not on the page:', page)
adb('shell', 'input', 'keyevent', 'KEYCODE_SLEEP'); time.sleep(10); adb('shell', 'input', 'keyevent', 'KEYCODE_WAKEUP'); adb('shell', 'wm', 'dismiss-keyguard'); time.sleep(2)
check('screen off and on')
adb('shell', 'settings put system accelerometer_rotation 0; settings put system user_rotation 1'); time.sleep(4); check('turned')
adb('shell', 'settings put system user_rotation 0'); time.sleep(3)
out = adb('shell', 'monkey', '-p', APP, '-s', sys.argv[2], '--throttle', '150', '--pct-syskeys', '0', '--pct-anyevent', '0', '--kill-process-after-error', '2500', ok=False)
print(out[-500:])
if 'CRASH' in out or 'NOT RESPONDING' in out: print(adb('logcat', '-d', '-b', 'crash')[-6000:]); sys.exit('FAILED: random taps')
adb('shell', 'am', 'start', '-W', '-n', f'{APP}/.MainActivity'); time.sleep(4)
check('2,500 random taps')
print('RESULT all passed')
