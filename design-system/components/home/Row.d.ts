export interface RowProps {
  title: string;
  /** Caption beside the title, e.g. "Свет, климат, сцены". */
  hint?: string;
  /** Tiles. Equal columns; up to 6 per row on the 1920 frame. */
  children: React.ReactNode;
}
export function Row(props: RowProps): JSX.Element;
