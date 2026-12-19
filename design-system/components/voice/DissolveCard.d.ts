export interface DissolveCardProps {
  /** push = a message from Home Assistant or the phone. reply = the answer to something the user asked. */
  kind?: 'push' | 'reply';
  /** Optional one-line headline. */
  title?: string;
  /** The message, 1-2 sentences. */
  body?: string;
  /** Who sent it, as a short label ("Home Assistant"). */
  source: string;
  /** Where the receipt went, e.g. "Осталось в журнале · 21:42". Do not omit for replies. */
  receipt?: string;
  /** Skip the entrance, drain bar and exit. Use in specimens and screenshots. */
  still?: boolean;
}
export function DissolveCard(props: DissolveCardProps): JSX.Element;
