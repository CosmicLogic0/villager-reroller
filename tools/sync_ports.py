#!/usr/bin/env python3
"""Copy the version-neutral reroll code from the main (26.x) mod into the ports tree (1.14.4 - 1.21.11).

The two copies differ only in a few calls the old versions spell differently; this applies those, so a change is
made once in src/main/java and then synced. Run from the repo root: python3 tools/sync_ports.py
"""
import re, pathlib

MAIN = pathlib.Path('src/main/java/dev/villagerreroller')
PORT = pathlib.Path('ports/src/common/dev/villagerreroller')

def port(text):
    text = text.replace('mc.gui.screen()', 'V.screen(mc)')
    text = re.sub(r'\b(p|player)\.getX\(\)', r'V.x(\1)', text)
    text = re.sub(r'\b(p|player)\.getZ\(\)', r'V.z(\1)', text)
    text = text.replace('b.canBeReplaced()', 'V.replaceable(b)')
    if 'V.' in text and 'import dev.villagerreroller.port.V;' not in text:
        text = text.replace('\nimport ', '\nimport dev.villagerreroller.port.V;\nimport ', 1)
    return text

for rel in ['reroll/RerollController.java', 'reroll/Calibration.java', 'reroll/SetupMemory.java']:
    src = (MAIN / rel).read_text()
    (PORT / rel).write_text(port(src))
    print('synced', rel)
