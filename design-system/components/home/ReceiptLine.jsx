import React from 'react';

export function ReceiptLine({ children }) {
  if (!children) return null;
  return <p className="ds-receipt">{children}</p>;
}
