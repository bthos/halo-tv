# XK03H baseline, 2026-12-19

Device at <tv-ip>:5555 (the DHCP address had moved from the <old-tv-ip> given). Android 11, 4 cores, 1.74 GB RAM. Raw data: `.tlk/scratch/xk03h-baseline/`.

## Lampa removed
`ru.twicker.lampa` disabled for user 0 (not uninstalled) and force-stopped. Undo: `pm enable ru.twicker.lampa`, also in `.tlk/scratch/xk03h-audit/restore-2026-12-19.sh`.

| | Lampa running | Lampa disabled (+20 s settle) |
|---|---|---|
| Free RAM (incl. cached) | 630 MB | 668 MB |
| Used RAM | 1,196 MB | 1,095 MB |
| ZRAM physical / swapped | 60 / 219 MB | 60 / 218 MB |

The Lampa-on figure was taken after the earlier cleanup, with the box already warm. It is one sample each. Lampa's own 257 MB resident (doc audit) is not all visible here because it was probably not in the foreground.

## Cold start (force-stop, then `am start -W`, 6 runs for Projectivy, 5 for stock)
| Launcher | TotalTime | PSS after 4 s |
|---|---|---|
| Projectivy 4.73 (`com.spocky.projengmenu`) | 928 (first), then 634-686 ms | 133-137 MB |
| Stock `com.google.android.tvlauncher` | 1414-1516 ms | 160-168 MB |

Stock was measured with Projectivy's accessibility redirect off. With the redirect on, `am start -W` returns TotalTime 0 for stock (the start is redirected), so those 6 rows are not valid. Stock startup is slower and larger than Projectivy.

These numbers are the "before" for the launcher spike (build task 1). Frame jank (`gfxinfo`) has not been measured: no interaction was scripted.
