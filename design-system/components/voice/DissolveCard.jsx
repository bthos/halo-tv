import React from 'react';
import { Icon } from '../core/Icon.jsx';
import { ReceiptLine } from '../home/ReceiptLine.jsx';

export function DissolveCard({ kind = 'push', title, body, source, receipt, still }) {
  const icon = kind === 'reply' ? 'message-square' : 'bell';
  return (
    <div className={still ? 'ds-card' : 'ds-card ds-dissolve'} role="status">
      <div className="ds-card__kicker"><Icon name={icon} size={24} />{source}</div>
      {title ? <div className="ds-card__title">{title}</div> : null}
      {body ? <p className="ds-card__body">{body}</p> : null}
      {receipt ? <div className="ds-card__foot"><ReceiptLine>{receipt}</ReceiptLine></div> : null}
      {still ? null : <div className="ds-card__bar" />}
    </div>
  );
}
