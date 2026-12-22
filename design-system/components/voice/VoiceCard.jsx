import React from 'react';
import { Icon } from '../core/Icon.jsx';

const COPY = {
  listening: { icon: 'mic', title: 'Слушаю', note: 'Микрофон включён · OK — отправить · Назад — отмена' },
  sending: { icon: 'mic', title: 'Home Assistant думает', note: 'Микрофон выключен' },
  silent: { icon: 'mic-off', title: 'Ничего не слышно', note: 'Нажмите кнопку поиска ещё раз и говорите ближе' },
  offline: { icon: 'wifi-off', title: 'Нет связи с Home Assistant', note: 'Запрос не отправлен' },
  denied: { icon: 'mic-off', title: 'Нет доступа к микрофону', note: 'Разрешите в настройках Halo TV' },
};
const LEVELS = [0.35, 0.6, 0.9, 0.5, 1, 0.7, 0.4];

export function VoiceCard({ state = 'listening', transcript, still }) {
  const c = COPY[state];
  const live = state === 'listening' && !still;
  return (
    <div className="ds-card" role="status">
      <div className="ds-voice" data-state={state} data-live={live ? 'true' : 'false'}>
        <div className="ds-voice__mic"><Icon name={c.icon} size={48} /></div>
        <div>
          <div className="ds-card__title">{c.title}</div>
          {state === 'listening' ? (
            <div className="ds-voice__levels" aria-hidden="true">
              {LEVELS.map((v, i) => <i key={i} style={{ '--lv': v, '--i': i }} />)}
            </div>
          ) : null}
          {transcript ? <p className="ds-card__body">{transcript}</p> : null}
          <div className="ds-card__foot t-caption">{c.note}</div>
        </div>
      </div>
    </div>
  );
}
