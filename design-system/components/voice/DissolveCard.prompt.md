A lower-third card that appears for a few seconds, drains a thin bar, and leaves; use it for any pushed message or reply instead of an assistant screen.

```jsx
<DissolveCard kind="reply" source="Home Assistant" body="Свет в гостиной выключен." receipt="Осталось в журнале · 21:42" />
```

Life is `--dur-message` (7 s). It never takes focus. Missed ones stay in the log reachable on UP.
