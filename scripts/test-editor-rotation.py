#!/usr/bin/env python3
"""Regression check for the unsaved add form. Dedicated test emulator only."""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

if len(sys.argv) != 2 or not re.fullmatch(r"emulator-\d+", sys.argv[1]):
    raise SystemExit("Usage: scripts/test-editor-rotation.py emulator-5554 (test emulator only)")
ADB = ["adb", "-s", sys.argv[1]]
def shell(*args):
    return subprocess.check_output(ADB + ["shell", *args], text=True, timeout=40).strip()
def nodes():
    path = "/sdcard/outflow-editor-test.xml"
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
def tap(n):
    x,y,X,Y = map(int,re.findall(r"\d+", n.get("bounds")))
    shell("input","tap",str((x+X)//2),str((y+Y)//2))
    time.sleep(1)
def lookup(label, desc=False):
    for _ in range(5):
        n = next((n for n in nodes() if n.get("content-desc" if desc else "text")==label),None)
        if n is not None:return n
        time.sleep(1)
    raise AssertionError("Missing "+label)
def has_draft():
    for _ in range(4):
        tree = nodes()
        if any(n.get("class")=="android.widget.EditText" and n.get("text")=="RotationDraft" for n in tree):
            return True
        scroll = next((n for n in tree if n.get("scrollable")=="true"),None)
        if scroll is None: return False
        x,y,X,Y = map(int,re.findall(r"\d+",scroll.get("bounds")))
        shell("input","swipe",str((x+X)//2),str(y+(Y-y)*3//4),str((x+X)//2),str(y+(Y-y)//5),"500")
        time.sleep(1)
    return False
def rotate(value):
    shell("wm","user-rotation","lock",str(value))
    for _ in range(10):
        if re.search(r"\bmRotation="+str(value)+r"\b",shell("dumpsys","window","displays")):
            time.sleep(2)
            return
        time.sleep(1)
    raise AssertionError("Android display rotation did not reach "+str(value))
original_acc=shell("settings","get","system","accelerometer_rotation")
original_rot=shell("settings","get","system","user_rotation")
try:
    rotate(0)
    shell("am","force-stop","com.outflow.app")
    shell("am","start","-W","-n","com.outflow.app/com.outflow.MainActivity")
    time.sleep(2)
    if any(n.get("text")=="Skip" for n in nodes()):tap(lookup("Skip"))
    tap(lookup("Add subscription",True))
    for _ in range(6):
        field=next((n for n in nodes() if n.get("class")=="android.widget.EditText"),None)
        if field is not None:break
        time.sleep(2)
    else:raise AssertionError("Editor input did not appear")
    tap(field)
    shell("input","text","RotationDraft")
    time.sleep(2)
    assert has_draft(),"Draft not entered before rotation"
    if "mInputShown=true" in shell("dumpsys","input_method"):
        shell("input","keyevent","4")
    time.sleep(1)
    assert has_draft(),"Draft not entered before rotation"
    rotate(1)
    # Rotate back as well; the form may scroll differently in landscape.
    assert has_draft(),"Draft missing after landscape rotation"
    rotate(0)
    assert has_draft(),"Draft missing after portrait rotation"
    print("PASS: unsaved subscription form and name retained across two rotations")
finally:
    shell("wm","user-rotation","free" if original_acc=="1" else "lock", *([] if original_acc=="1" else [original_rot]))
    shell("am","force-stop","com.outflow.app")
