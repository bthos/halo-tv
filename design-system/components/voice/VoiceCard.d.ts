export interface VoiceCardProps {
  /**
   * listening = key tapped, microphone live (always show the mic mark and the "Микрофон включён" line).
   * sending = audio sent, waiting for Home Assistant; the microphone is already off.
   * silent = nothing heard before the timeout. offline = Home Assistant unreachable, nothing was sent.
   * denied = the microphone permission is missing.
   */
  state?: 'listening' | 'sending' | 'silent' | 'offline' | 'denied';
  /** What was heard so far, if the speech recognizer returns text. */
  transcript?: string;
  /** Freeze the level bars (specimens and screenshots). */
  still?: boolean;
}
export function VoiceCard(props: VoiceCardProps): JSX.Element;
