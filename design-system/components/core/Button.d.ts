export interface ButtonProps {
  /** primary = the one action the screen proposes (OK on the Tip). secondary = default. quiet = dismiss. */
  variant?: 'primary' | 'secondary' | 'quiet';
  /** Lucide icon name shown before the label. */
  icon?: string;
  disabled?: boolean;
  /** Draws the focus ring. On a real device focus comes from the D-pad; use this in static specimens. */
  focused?: boolean;
  onClick?: () => void;
  children: React.ReactNode;
}
export function Button(props: ButtonProps): JSX.Element;
