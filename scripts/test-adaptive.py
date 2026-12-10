#!/usr/bin/env python3
"""Dialog continuity and narrow/large-text accessibility smoke. Test emulator only.
Use a synthetic full backup fixture with 'Upgrade fixture GBP' as a subscription.
No destructive reset is confirmed. Restores fixture on dedicated emulator.
"""
import re,subprocess,sys,time,xml.etree.ElementTree as ET
from pathlib import Path
if len(sys.argv)!=3 or not re.fullmatch(r"emulator-\d+",sys.argv[1]):
    raise SystemExit("Usage: scripts/test-adaptive.py emulator-5554 synthetic-fixture.json")
adb=["adb","-s",sys.argv[1]]
def cmd(*args):return subprocess.check_output(adb+list(args),text=True,timeout=60).strip()
def shell(*args):return cmd("shell",*args)
def nodes():
    path="/sdcard/outflow-adaptive.xml"
    for _ in range(6):
        shell("rm","-f",path)
        try:
            shell("uiautomator","dump",path)
            tree=list(ET.fromstring(shell("cat",path)).iter("node"))
            if tree:return tree
        except (subprocess.CalledProcessError,subprocess.TimeoutExpired,ET.ParseError):pass
        time.sleep(2)
    raise AssertionError("No fresh UI hierarchy")
def bounds(n):return tuple(map(int,re.findall(r"\d+",n.get("bounds"))))
def tap(n):
    x,y,X,Y=bounds(n)
    shell("input","tap",str((x+X)//2),str((y+Y)//2))
    time.sleep(2)
def scroll(tree,up=True):
    n=next((n for n in tree if n.get("class")=="android.widget.ScrollView" and n.get("scrollable")=="true"),None)
    if n is None:raise AssertionError("No scroll view")
    x,y,X,Y=bounds(n);a,b=y+int((Y-y)*.8),y+int((Y-y)*.2)
    if not up:a,b=b,a
    shell("input","swipe",str((x+X)//2),str(a),str((x+X)//2),str(b),"450")
    time.sleep(1)
def get(label,seek=False,desc=False):
    for _ in range(12 if seek else 6):
        tree=nodes()
        n=next((n for n in tree if n.get("content-desc" if desc else "text")==label and bounds(n)[3]-bounds(n)[1]>20),None)
        if n is not None:return n
        if seek:scroll(tree)
        else:time.sleep(1)
    raise AssertionError("Missing "+label)
def rotate(n):
    shell("wm","user-rotation","lock",str(n))
    for _ in range(10):
        if re.search(r"\bmRotation="+str(n)+r"\b",shell("dumpsys","window","displays")):
            time.sleep(3);return
        time.sleep(1)
    raise AssertionError("Rotation not confirmed")
def launch():
    shell("am","force-stop","com.outflow.app")
    shell("am","start","-W","-n","com.outflow.app/com.outflow.MainActivity")
    time.sleep(3)
def settings():
    tap(get("Open settings",desc=True))
def check_field_label(label):
    for _ in range(15):
        tree=nodes()
        for n in tree:
            if n.get("class")=="android.widget.EditText" and (n.get("text")==label or n.get("content-desc")==label or any(k.get("text")==label for k in n.iter("node"))):
                if bounds(n)[3]-bounds(n)[1]>=60:return n
        scroll(tree)
    raise AssertionError("No labelled field: "+label)
assert "Override size:" not in shell("wm","size") and "Override density:" not in shell("wm","density")
font=shell("settings","get","system","font_scale")
acc=shell("settings","get","system","accelerometer_rotation")
rot=shell("settings","get","system","user_rotation")
try:
    rotate(0)
    launch()
    if any(n.get("text")=="Skip" for n in nodes()):tap(get("Skip"))
    cmd("push",str(Path(sys.argv[2])),"/sdcard/Download/outflow-upgrade-fixture.json")
    settings()
    tap(get("Restore full backup (JSON)",seek=True))
    # Select fixture, then verify confirmation across actual rotation.
    tree=nodes()
    if not any(n.get("text")=="outflow-upgrade-fixture.json" for n in tree):
        tap(get("Show roots",desc=True));tap(get("Downloads"))
    tap(get("outflow-upgrade-fixture.json"))
    get("Continue")
    rotate(1)
    get("Continue")
    rotate(0)
    tap(get("Continue"))
    get("Upgrade fixture GBP")
    print("PASS: restore confirmation survived actual rotations",flush=True)
    tap(get("Upgrade fixture GBP"))
    get("Subscription details")
    rotate(1)
    get("Subscription details",seek=True)
    rotate(0)
    get("Subscription details")
    get("Upgrade fixture GBP")
    print("PASS: subscription details retained across actual rotations",flush=True)
    launch()
    settings()
    tap(get("Reset database",seek=True))
    get("Reset database?")
    rotate(1)
    tap(get("Continue"))
    get("Type RESET to confirm.")
    rotate(0)
    get("Type RESET to confirm.")
    tap(get("Cancel"))
    launch()
    get("Upgrade fixture GBP")
    print("PASS: reset warning and typed-confirmation stage retained; cancel left data intact",flush=True)
    shell("wm","size","720x1600")
    shell("wm","density","360")
    shell("settings","put","system","font_scale","2.0")
    time.sleep(3)
    launch()
    get("Outflow")
    tap(get("Add subscription",desc=True))
    check_field_label("Name")
    check_field_label("Amount")
    for label in ("None","1 day before","7 days before"):
        n=get(label,seek=True)
        print("Visible reminder choice:",label,bounds(n),flush=True)
    tap(get("1 day before"))
    get("Vibration",seek=True)
    check_field_label("Add a note")
    print("PASS: 320dp / 200% text editor fields and reminder choices accessible by UI hierarchy",flush=True)
finally:
    shell("am","force-stop","com.google.android.documentsui")
    shell("am","force-stop","com.outflow.app")
    shell("wm","size","reset");shell("wm","density","reset")
    if font=="null":shell("settings","delete","system","font_scale")
    else:shell("settings","put","system","font_scale",font)
    shell("wm","user-rotation","free" if acc=="1" else "lock",*([] if acc=="1" else [rot]))
