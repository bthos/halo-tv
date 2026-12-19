export interface ReceiptLineProps {
  /**
   * Why the system chose this, in one line, with the evidence as numbers ("6 из последних 7 вечеров в это время").
   * Empty or undefined renders nothing: with thin evidence show no claim rather than a weak one.
   */
  children?: React.ReactNode;
}
export function ReceiptLine(props: ReceiptLineProps): JSX.Element | null;
