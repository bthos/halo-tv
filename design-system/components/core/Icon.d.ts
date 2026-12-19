export interface IconProps {
  /** Lucide icon name, e.g. "lightbulb", "cable", "power". Never an emoji. */
  name: string;
  /** Edge length in px. Default 32. Do not go below 28 on the 1920 x 1080 frame. */
  size?: number;
  /** Accessible name. Omit for decorative icons. */
  label?: string;
}
export function Icon(props: IconProps): JSX.Element;
