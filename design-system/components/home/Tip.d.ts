export interface TipProps {
  /** Small line above the title: what this is ("Предложение на сейчас", "HDMI 2: устройство проснулось"). */
  kicker?: string;
  /** The single best proposal, in display type: "Продолжить Plex". */
  title: string;
  /** Why this one. See ReceiptLine; leave out when evidence is thin. */
  receipt?: string;
  /** The label of the action OK performs. Anything that changes the room needs a second OK (see Tile armed). */
  action: string;
  /** Lucide icon for the action. */
  icon?: string;
  /** The Tip sits where focus lands on Home, so it is normally focused. */
  focused?: boolean;
  onSelect?: () => void;
}
export function Tip(props: TipProps): JSX.Element;
