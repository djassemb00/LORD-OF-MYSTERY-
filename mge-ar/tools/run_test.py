#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Run mge-ar/tools/test_patch.lua under LuaJIT (lupa) with stubbed LOVE.

Usage:  python mge-ar/tools/run_test.py
Environment: MGE_PRISTINE=/tmp/mge/game (extracted original game files).
"""
import os, sys
try:
    import lupa.luajit21 as lupa
except ImportError:
    print("Install lupa first: pip install lupa")
    sys.exit(2)

os.environ.setdefault('MGE_ROOT', '.')
os.environ.setdefault('MGE_PRISTINE', '/tmp/mge/game/')
L = lupa.LuaRuntime(unpack_returned_tuples=True)
src = open(os.path.join(os.path.dirname(__file__), 'test_patch.lua'), encoding='utf-8').read()
try:
    L.execute(src)
except Exception as e:
    print('LUA ERROR:', e)
    sys.exit(2)
