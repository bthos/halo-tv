The card shown from key tap to answer; use it for every state of a voice request, including the failures.

```jsx
<VoiceCard state="listening" transcript="выключи свет в гостиной" />
<VoiceCard state="silent" />
```

States: listening, sending, silent, offline, denied. A live microphone is never hidden: the mic mark and the line saying so stay on screen. Hands over to DissolveCard (kind="reply") with the answer. The voice feature spec is not written; this is a design surface, not a promise it ships.
