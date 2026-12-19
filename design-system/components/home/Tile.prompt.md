A spine tile: one fixed position on Home (input, app, Home Assistant entity); use it in a Row, never as a moving card.

```jsx
<Tile icon="cable" label="HDMI 1" status="приставка включена" state="on" />
<Tile icon="lightbulb" label="Свет" status="нет связи · 3 ч назад" state="stale" />
<Tile icon="power" label="Выключить всё" status="нажмите OK ещё раз" state="armed" />
```

States: off, on, stale, armed. A tile never changes position while Home is visible.
