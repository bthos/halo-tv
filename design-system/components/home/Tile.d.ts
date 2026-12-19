export interface TileProps {
  /** Lucide icon name. */
  icon?: string;
  label: string;
  /** One short line: the state in words ("3 лампы · включено"). Numbers, no adjectives. */
  status?: string;
  /**
   * off = idle. on = the thing is running (status turns ok-green, surface rises one step).
   * stale = the state is old or unreachable; say how old in the status. Never show a stale value as current.
   * armed = a command that changes the room is waiting for a second OK; status says so.
   */
  state?: 'off' | 'on' | 'stale' | 'armed';
  focused?: boolean;
  onSelect?: () => void;
}
export function Tile(props: TileProps): JSX.Element;
