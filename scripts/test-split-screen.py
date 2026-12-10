#!/usr/bin/env python3
"""Actual Android split-screen regression, API37 test emulator only."""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

if len(sys.argv)!=2 or not re.fullmatch(r"emulator-\d+",sys.argv[1]):
    raise SystemExit("Usage: scripts/test-split-screen.py emulator-5554")
adb=["adb","-s",sys.argv[1]]
def shell(*args):
    return subprocess.check_output(adb+["shell",*args],text=True,timeout=60).strip()
def nodes():
    path="/sdcard/outflow-split-test.xml"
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
def lookup(label,desc=False):
    for _ in range(6):
        n=next((n for n in nodes() if n.get("content-desc" if desc else "text")==label),None)
        if n is not None:return n
        time.sleep(2)
    raise AssertionError("Missing "+label)
def swipe(tree,up):
    n=next((n for n in tree if n.get("class")=="android.widget.ScrollView" and n.get("scrollable")=="true"),None)
    if n is None:raise AssertionError("Editor not scrollable: "+str([(k.get("text"),k.get("class")) for k in tree if k.get("text")]))
    x,y,X,Y=bounds(n)
    a,b=y+(Y-y)*4//5,y+(Y-y)//5
    if not up:a,b=b,a
    shell("input","swipe",str((x+X)//2),str(a),str((x+X)//2),str(b),"400")
    time.sleep(1)
def field(text,placeholder=False):
    for direction in (True,False,True):
        for _ in range(10):
            tree=nodes()
            for n in tree:
                if n.get("class")!="android.widget.EditText":continue
                x,y,X,Y=bounds(n)
                if Y-y<65:continue
                match=n.get("text")==text
                if placeholder:
                    match=any(k.get("text")==text for k in n.iter("node"))
                if match:return n
            swipe(tree,direction)
    raise AssertionError("Missing field "+text)
def enter(label,value):
    tap(field(label,True))
    shell("input","text",value)
    time.sleep(2)
    if "mInputShown=true" in shell("dumpsys","input_method"):
        shell("input","keyevent","4")
    field(value)
    print("Entered and verified "+label,flush=True)
def assert_fields():
    for value in ("SplitDraft","12.34","SplitNote"):field(value)
    print("PASS: all three draft fields retained",flush=True)
def task_line(package):
    return next((l for l in shell("dumpsys","activity","activities").splitlines()
        if "* Task{" in l and " A=" in l and package in l and "mode=" in l),None)
def task_id(package):
    line=task_line(package)
    assert line,"No task for "+package
    return re.search(r"#(\d+)",line).group(1)
def verify_mode(package,mode):
    for _ in range(10):
        line=task_line(package)
        if line and "mode="+mode in line and "visible=true" in line:
            print(line.strip(),flush=True)
            return
        time.sleep(1)
    raise AssertionError("Not visible in "+mode+": "+str(line))
assert shell("am","supports-split-screen-multi-window")=="true"
task=None
try:
    shell("am","force-stop","com.outflow.app")
    shell("am","start","-W","-n","com.outflow.app/com.outflow.MainActivity")
    time.sleep(3)
    if any(n.get("text")=="Skip" for n in nodes()):tap(lookup("Skip"))
    tap(lookup("Add subscription",True))
    enter("Name","SplitDraft")
    enter("Amount","12.34")
    enter("Add a note","SplitNote")
    assert_fields()
    task=task_id("com.outflow.app")
    shell("am","start","-W","-a","android.settings.SETTINGS")
    shell("wm","shell","splitscreen","moveToSideStage",task,"0")
    verify_mode("com.outflow.app","multi-window")
    verify_mode("com.android.settings.root","multi-window")
    tree=nodes()
    print("After split, before scrolling:",[(n.get("text"),n.get("class"),n.get("bounds")) for n in tree if n.get("text") or n.get("scrollable")=="true"],flush=True)
    assert_fields()
    shell("wm","shell","splitscreen","switchSplitPosition")
    time.sleep(3)
    verify_mode("com.outflow.app","multi-window")
    assert_fields()
    shell("wm","shell","splitscreen","exitSplitScreen",task)
    verify_mode("com.outflow.app","fullscreen")
    assert_fields()
    print("PASS: actual split-screen entry, swap, exit; name, price and notes retained",flush=True)
finally:
    if task and "mode=multi-window" in (task_line("com.outflow.app") or ""):
        shell("wm","shell","splitscreen","exitSplitScreen",task)
    shell("am","force-stop","com.outflow.app")
