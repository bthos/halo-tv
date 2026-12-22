import React from 'react';
import { HomeScreen, ROWS } from './HomeScreen.jsx';
import { CalibrationScreen, floorFromSquare } from './CalibrationScreen.jsx';
import { DissolveCard } from '../../components/voice/DissolveCard.jsx';
import { VoiceCard } from '../../components/voice/VoiceCard.jsx';

const COLS = { strip: 1, tip: 1, room: 4, shelf: 4, library: 4 };

export function App({ onFloor }) {
  const [screen, setScreen] = React.useState('home');
  const [focus, setFocus] = React.useState({ row: 'tip', col: 0 });
  const [state, setState] = React.useState({ hdmi: true, lights: true, armed: false });
  const [voice, setVoice] = React.useState(null);      // null | listening | sending | silent
  const [card, setCard] = React.useState(null);        // { key, kind, source, title, body, receipt }
  const [log, setLog] = React.useState(1);
  const [square, setSquare] = React.useState();
  const [cursor, setCursor] = React.useState(1);      // 1-9 a square, 0 the Done button
  const timers = React.useRef([]);

  const clear = () => { timers.current.forEach(clearTimeout); timers.current = []; };
  const later = (fn, ms) => timers.current.push(setTimeout(fn, ms));
  const show = (c) => {
    setCard({ ...c, key: Math.random() });
    later(() => { setCard(null); setLog((n) => n + 1); }, 7000);
  };

  const startVoice = () => {
    clear(); setCard(null); setVoice('listening');
    later(() => setVoice('sending'), 3000);
    later(() => {
      setVoice(null);
      setState((s) => ({ ...s, lights: false }));
      show({ kind: 'reply', source: 'Home Assistant', body: 'Свет в гостиной выключен.', receipt: 'Осталось в журнале · 21:42' });
    }, 4800);
  };

  const press = () => {
    const { row, col } = focus;
    if (row === 'tip') show({ kind: 'push', source: 'Halo TV', title: 'Открываю Plex', body: 'Здесь запустилось бы приложение.' });
    if (row === 'strip') show({ kind: 'push', source: 'Home Assistant', title: 'Стирка закончилась', body: 'Можно доставать бельё.', receipt: 'Осталось в журнале · 21:30' });
    if (row === 'room') {
      if (col === 0) setState((s) => ({ ...s, hdmi: !s.hdmi }));
      if (col === 1) setState((s) => ({ ...s, lights: !s.lights }));
      if (col === 2) show({ kind: 'push', source: 'Home Assistant', body: 'Сцена «Кино» затемнит гостиную.', receipt: 'Запущено в 21:41' });
      if (col === 3) {
        if (!state.armed) { setState((s) => ({ ...s, armed: true })); later(() => setState((s) => ({ ...s, armed: false })), 5000); }
        else { setState({ hdmi: false, lights: false, armed: false }); show({ kind: 'push', source: 'Home Assistant', body: 'Свет и приставка выключены.', receipt: 'Осталось в журнале · 21:43' }); }
      }
    }
    if (row === 'library' && col === 2) setScreen('calibrate');
    if (row === 'library' && col === 3) show({ kind: 'push', source: 'Журнал', body: `${log} сообщений за сегодня.` });
  };

  React.useEffect(() => {
    const onKey = (e) => {
      const k = e.key;
      if (screen === 'calibrate') {
        if (k === 'Escape') setScreen('home');
        else if (k === 'ArrowRight') setCursor((c) => (c === 0 ? 0 : Math.min(9, c + 1)));
        else if (k === 'ArrowLeft') setCursor((c) => (c === 0 ? 9 : Math.max(1, c - 1)));
        else if (k === 'ArrowDown' && square != null) setCursor(0);
        else if (k === 'ArrowUp') setCursor(square ?? 1);
        else if (k === 'Enter') {
          if (cursor === 0) setScreen('home');
          else { setSquare(cursor); onFloor && onFloor(floorFromSquare(cursor)); }
        }
        else return;
        e.preventDefault();
        return;
      }
      if (k === 'v' || k === 'V' || k === 'м' || k === 'М') { startVoice(); e.preventDefault(); return; }
      if (k === 'Escape' && voice) { clear(); setVoice(null); return; }
      const rows = ROWS;
      const i = rows.indexOf(focus.row);
      if (k === 'ArrowDown' && i < rows.length - 1) setFocus({ row: rows[i + 1], col: Math.min(focus.col, COLS[rows[i + 1]] - 1) });
      else if (k === 'ArrowUp' && i > 0) setFocus({ row: rows[i - 1], col: Math.min(focus.col, COLS[rows[i - 1]] - 1) });
      else if (k === 'ArrowRight') setFocus({ ...focus, col: Math.min(focus.col + 1, COLS[focus.row] - 1) });
      else if (k === 'ArrowLeft') setFocus({ ...focus, col: Math.max(focus.col - 1, 0) });
      else if (k === 'Enter') press();
      else return;
      e.preventDefault();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  });

  React.useEffect(() => () => clear(), []);

  const chips = [{ icon: 'tv', label: 'Проектор прогрет', tone: 'ok' }];
  if (voice === 'listening') chips.push({ icon: 'mic', label: 'Микрофон включён', tone: 'warn' });
  else if (log > 0) chips.push({ icon: 'bell', label: `${log} в журнале` });

  if (screen === 'calibrate') {
    return (
      <CalibrationScreen
        square={square}
        cursor={cursor}
        onPick={(k) => { setSquare(k); onFloor && onFloor(floorFromSquare(k)); }}
        onDone={() => setScreen('home')}
        onCancel={() => setScreen('home')}
      />
    );
  }

  return (
    <>
      <HomeScreen focus={focus} time="21:40" chips={chips} state={state} />
      {voice || card ? (
        <div style={{ position: 'absolute', left: 'var(--safe-x)', bottom: 'var(--safe-y)' }}>
          {voice ? <VoiceCard state={voice} transcript={voice === 'listening' ? undefined : 'выключи свет в гостиной'} /> : null}
          {!voice && card ? <DissolveCard key={card.key} {...card} /> : null}
        </div>
      ) : null}
    </>
  );
}
