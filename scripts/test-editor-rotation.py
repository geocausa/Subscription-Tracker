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
    shell("uiautomator", "dump", path)
    return list(ET.fromstring(shell("cat", path)).iter("node"))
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
    return any(n.get("class")=="android.widget.EditText" and n.get("text")=="RotationDraft" for n in nodes())
original_acc=shell("settings","get","system","accelerometer_rotation")
original_rot=shell("settings","get","system","user_rotation")
try:
    shell("settings","put","system","accelerometer_rotation","0")
    shell("settings","put","system","user_rotation","0")
    shell("am","force-stop","com.outflow.app")
    shell("am","start","-W","-n","com.outflow.app/com.outflow.MainActivity")
    time.sleep(2)
    if any(n.get("text")=="Skip" for n in nodes()):tap(lookup("Skip"))
    tap(lookup("Add subscription",True))
    tap(next(n for n in nodes() if n.get("class")=="android.widget.EditText"))
    shell("input","text","RotationDraft")
    shell("input","keyevent","4")
    time.sleep(1)
    assert has_draft(),"Draft not entered before rotation"
    shell("settings","put","system","user_rotation","1")
    time.sleep(3)
    # Rotate back as well; the form may scroll differently in landscape.
    assert has_draft(),"Draft missing after landscape rotation"
    shell("settings","put","system","user_rotation","0")
    time.sleep(3)
    assert has_draft(),"Draft missing after portrait rotation"
    print("PASS: unsaved subscription form and name retained across two rotations")
finally:
    shell("settings","put","system","user_rotation",original_rot)
    shell("settings","put","system","accelerometer_rotation",original_acc)
    shell("am","force-stop","com.outflow.app")
