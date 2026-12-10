#!/usr/bin/env python3
"""Fold posture + explicit viewport-resize regression on a dedicated foldable AVD.
Uses actual emulator hinge controls; a size override independently exercises cover layouts.
Never run on a physical device.
"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

if len(sys.argv) not in (2,3) or not re.fullmatch(r"emulator-\d+",sys.argv[1]):
    raise SystemExit("Usage: scripts/test-foldable.py emulator-5554 [cover-viewport-WxH]")
cover_size = sys.argv[2] if len(sys.argv)==3 else "884x2208"
if not re.fullmatch(r"[1-9]\d{2,3}x[1-9]\d{2,3}",cover_size): raise SystemExit("Invalid viewport size")
adb=["adb","-s",sys.argv[1]]
def call(*args):
    return subprocess.check_output(adb+list(args),text=True,timeout=60).strip()
def shell(*args):return call("shell",*args)
def nodes():
    path="/sdcard/outflow-fold-test.xml"
    for _ in range(6):
        shell("rm","-f",path)
        try:
            shell("uiautomator","dump",path)
            tree=ET.fromstring(shell("cat",path))
            if list(tree.iter("node")):
                return list(tree.iter("node"))
        except (subprocess.CalledProcessError,subprocess.TimeoutExpired,ET.ParseError):
            pass
        time.sleep(2)
    raise AssertionError("No fresh Android UI hierarchy after retries")
def lookup(label,desc=False):
    for _ in range(5):
        item=next((n for n in nodes() if n.get("content-desc" if desc else "text")==label),None)
        if item is not None:return item
        time.sleep(1)
    raise AssertionError("Missing "+label)
def tap(n):
    x,y,X,Y=map(int,re.findall(r"\d+",n.get("bounds")))
    shell("input","tap",str((x+X)//2),str((y+Y)//2))
    time.sleep(1)
def posture(name):
    for _ in range(10):
        state=shell("cmd","device_state","state")
        if "name='"+name+"'" in state:
            print("Verified posture: "+name,flush=True)
            time.sleep(2)
            return
        time.sleep(1)
    raise AssertionError("Expected "+name+": "+state)
def assert_draft():
    for _ in range(5):
        tree=nodes()
        if any(n.get("class")=="android.widget.EditText" and n.get("text")=="FoldableDraft" for n in tree):return
        scroll=next((n for n in tree if n.get("scrollable")=="true"),None)
        if scroll is None:break
        x,y,X,Y=map(int,re.findall(r"\d+",scroll.get("bounds")))
        shell("input","swipe",str((x+X)//2),str(y+(Y-y)*3//4),str((x+X)//2),str(y+(Y-y)//5),"500")
        time.sleep(1)
    raise AssertionError("Unsaved editor text missing")
def resize(size):
    shell("wm","size",size)
    time.sleep(3)
    assert ("Override size: "+size in shell("wm","size")) if size!="reset" else ("Override size:" not in shell("wm","size"))
def close_and_launch():
    shell("am","force-stop","com.outflow.app")
    shell("am","start","-W","-n","com.outflow.app/com.outflow.MainActivity")
    time.sleep(2)
assert all(x in shell("cmd","device_state","print-states") for x in ["CLOSED","HALF_OPENED","OPENED"]),"Not a suitable foldable emulator"
assert "Override size:" not in shell("wm","size"),"Reset test AVD display override before starting"
try:
    call("emu","sensor","set","hinge-angle0","180")
    posture("OPENED")
    close_and_launch()
    if any(n.get("text")=="Skip" for n in nodes()):tap(lookup("Skip"))
    tap(lookup("Add subscription",True))
    for _ in range(6):
        field=next((n for n in nodes() if n.get("class")=="android.widget.EditText"),None)
        if field is not None:break
        time.sleep(2)
    else:raise AssertionError("Editor input did not appear")
    tap(field)
    shell("input","text","FoldableDraft")
    time.sleep(2)
    assert_draft()
    if "mInputShown=true" in shell("dumpsys","input_method"):
        shell("input","keyevent","4")
    time.sleep(1)
    assert_draft()
    call("emu","sensor","set","hinge-angle0","0")
    posture("CLOSED")
    assert_draft()
    resize(cover_size)
    assert_draft()
    print("PASS: unsaved draft survives closed posture and reduced cover viewport",flush=True)
    call("emu","sensor","set","hinge-angle0","90")
    posture("HALF_OPENED")
    assert_draft()
    call("emu","sensor","set","hinge-angle0","180")
    posture("OPENED")
    resize("reset")
    assert_draft()
    print("PASS: unsaved draft survives half-open and unfolded viewport",flush=True)
    # Settings and reports remain navigable as window bounds change.
    close_and_launch()
    tap(lookup("Open settings",True))
    lookup("Settings")
    resize(cover_size)
    lookup("Settings")
    resize("reset")
    lookup("Settings")
    print("PASS: Settings remains open across cover/inner viewport changes",flush=True)
    close_and_launch()
    tap(lookup("Tap for reports"))
    lookup("Spending reports")
    resize(cover_size)
    lookup("Spending reports")
    resize("reset")
    lookup("Spending reports")
    print("PASS: Reports remains open across cover/inner viewport changes",flush=True)
finally:
    shell("wm","size","reset")
    call("emu","sensor","set","hinge-angle0","180")
    shell("am","force-stop","com.outflow.app")
