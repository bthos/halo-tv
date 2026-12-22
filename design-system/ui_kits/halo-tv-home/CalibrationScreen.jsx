import React from 'react';
import { StepWedge, floorFromSquare } from '../../components/setup/StepWedge.jsx';
import { Button } from '../../components/core/Button.jsx';

export { floorFromSquare };

export function CalibrationScreen({ square, cursor, onPick, onDone, onCancel }) {
  return (
    <div className="safe" style={{ display: 'flex', flexDirection: 'column', gap: 40, justifyContent: 'center' }}>
      <div>
        <div className="t-caption">Первый запуск · шаг 1 из 1</div>
        <div className="t-headline" style={{ marginTop: 8 }}>Настроим под вашу стену</div>
        <p className="t-body" style={{ color: 'var(--fg-2)', maxWidth: '44ch', margin: '16px 0 0' }}>
          Проектор не умеет показывать чёрный, поэтому тёмные оттенки на стене сливаются. Мы запомним, какие вы различаете.
        </p>
      </div>
      <StepWedge value={square} focusedSquare={cursor > 0 ? cursor : undefined} onChange={onPick} />
      <div className="row">
        <Button variant="primary" focused={cursor === 0} onClick={onDone}>Готово</Button>
        <Button variant="quiet" onClick={onCancel}>Назад</Button>
        {square != null ? <span className="t-caption">Выбрано: {square} из 9</span> : null}
      </div>
    </div>
  );
}
