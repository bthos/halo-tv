export interface StatusChip {
  label: string;
  /** Lucide icon name. */
  icon?: string;
  /** Colour of the label. Omit for neutral. */
  tone?: 'ok' | 'warn' | 'danger';
}
export interface StatusStripProps {
  /** Plain type, not a logo: no logo exists for this product. */
  brand?: string;
  /** 24 h time, "21:40". */
  time: string;
  /** What the UP axis shows: banners, stale warnings, a live microphone. At most 3. */
  chips?: StatusChip[];
}
export function StatusStrip(props: StatusStripProps): JSX.Element;
