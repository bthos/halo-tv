import React from 'react';
import { Button } from '../core/Button.jsx';
import { ReceiptLine } from './ReceiptLine.jsx';

export function Tip({ kicker, title, receipt, action, icon = 'play', focused, onSelect }) {
  return (
    <div className="ds-tip ds-focusable" tabIndex={0} data-focused={focused ? 'true' : undefined} onClick={onSelect}>
      <div>
        {kicker ? <div className="ds-tip__kicker">{kicker}</div> : null}
        <div className="ds-tip__title">{title}</div>
        <ReceiptLine>{receipt}</ReceiptLine>
      </div>
      <div className="ds-tip__action">
        <Button variant="primary" icon={icon}>{action}</Button>
      </div>
    </div>
  );
}
