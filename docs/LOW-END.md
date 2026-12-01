# Running on budget phones

The measured phones in [PERFORMANCE.md](PERFORMANCE.md) are a Poco F3 and a Pixel 10. This page is
for the other end of the range: a Galaxy A05-class phone (a Helio G85 or Snapdragon 680, four
gigabytes of RAM, a 720p screen) and everything near it. Nothing here is new engine work; it is
what the app already does on such a phone and what a person can change to make the most of it.

## What a budget phone changes

The guest runs through TCG translation, so the frame rate is decided by the host CPU, and a
budget SoC offers much less of it than the measured phones do. The engine keeps itself and the
vCPU on the phone's fast cores (Runtime.cpp's `prefer_fast_cores`, and the vCPU mask in
`cpu_affinity.h`); on a 2+6 Helio G85 the fast cores are **two** Cortex-A75s, which the vCPU, the
engine's own threads and the app's GL worker all share. That is the shape of the machine, not a
bug the app can fix: the budget goes further on an iPod touch 2G than on a newer guest for the
same reason it does on the measured phones.

Memory is the second constraint. The engine, the guest's RAM and the phone's own system share
four gigabytes, with zram between them; when pressure rises, Android tightens or kills, and a
session dies instead of slowing down.

## What the app does on a low-RAM phone

The app reads the phone once per engine start (`DeviceProfile.kt`) and writes what it found to
the log (`Device profile: RAM 3.6 GB, 2 fast of 8 cores, low-end profile on`); the same line is
in every exported log bundle, so a bug report carries it.

On a phone whose usable RAM is under 5 GiB, or one Android itself flags as a low-RAM device:

- The guest's RAM is **not** requested as transparent huge pages (`LT_RAM_HUGEPAGE=off`). Huge
  pages save TLB misses in translated code -- a measured win on an 8 GB phone -- but they commit
  memory in 2 MiB chunks, which on a 4 GB phone turns into zram churn and lowmemorykiller
  pressure. The TLB savings are worth less than the memory they cost there.
- Nothing else changes. The frame-rate path is measured work on the test phones, and no trigger
  in the profile can fire on them (8 GB and 12 GB phones cannot reach the line), so a budget
  phone gets an opt-out and the measured phones keep exactly what was measured.

A debug build can put any engine knob back per phone: `run-as org.un1box.android` and a
`files/debug-env` file of `KEY=VALUE` lines (see [PERFORMANCE.md](PERFORMANCE.md)). The overlay
and the scaling settings below are ordinary Settings switches, on any build.

## Picking a guest

The device table in the [README](../README.md) is the guide, and on a budget phone the gaps
widen. Start with the **iPod touch 2G on iOS 3.1.3**: it is the fastest guest the project has,
and the one the preparation flow walks you through first. The iPod touch 4G on 6.1.6 is the step
up in app range and the step down in speed. The iPhone 5 on 10.3.4 needs about 10 GB free for
preparation and runs much slower than the other devices everywhere; on a budget phone it is not
the guest to judge the app by.

## Settings that are worth a check

| Setting | Where | Why |
| --- | --- | --- |
| Performance overlay | Settings | Useful once to see the frame rate, then off: it draws on the same threads a budget phone is short of. |
| Detailed timing / hitch button | Settings | Diagnosis tools; leave them off until something needs diagnosing. |
| Screen scaling | Settings | The guest's 320x480 arrives on a 720x1600 panel; both scaling modes cost about the same, so pick by taste, but know the present path is smallest when the surface is closest to the guest's size (Fullscreen rather than a tall device frame). |
| Camera, microphone | Settings | Both are off by default and both cost real work when on; a budget phone feels the difference. |

## Heat, storage and patience

A budget SoC holds its peak clock for a few minutes and then trades it for temperature; a phone
in a case, in the sun, or charging while playing will drop further and earlier. Short sessions
and a bare-backed phone run faster than one long one. Leave storage headroom too: preparation
needs it (about 1 GB for the iPod touch 2G's system), and a nearly full data partition makes the
NAND page files slower to grow into.

## What to send with a bug report

Export the logs (Settings, or the buttons in the device view) -- the bundle now carries the
device profile line, so "it is slow" on an A05 and on a Poco F3 arrive as two different, readable
reports. The maintainers' benchmark harness in `tools/perf/` is adb-only and is not needed for
that; the overlay's FPS number and what game, at what moment, is enough.
