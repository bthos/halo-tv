The first-run calibration: nine squares stepping up from the wall colour; use it on first run and under Settings -> Recalibrate.

```jsx
const [k, setK] = React.useState();
<StepWedge value={k} onChange={setK} />
// then set --floor on the root element to floorFromSquare(k)
```

Squares step by 0.012 lightness from the wall. A washed-out wall hides the first squares, so the first visible one is high, and the floor rises: wider surface steps, a thicker ring, heavier type. The square-to-floor mapping is a proposal that still needs a measurement on the real projector.
