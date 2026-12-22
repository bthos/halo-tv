import React from 'react';
import { StatusStrip } from '../../components/home/StatusStrip.jsx';
import { Tip } from '../../components/home/Tip.jsx';
import { Tile } from '../../components/home/Tile.jsx';
import { Row } from '../../components/home/Row.jsx';

export const ROWS = ['strip', 'tip', 'room', 'shelf', 'library'];

export function HomeScreen({ focus, time, chips, state }) {
  const f = (row, col = 0) => focus.row === row && focus.col === col;
  return (
    <div className="safe" style={{ display: 'flex', flexDirection: 'column', gap: 28 }}>
      <StatusStrip time={time} chips={chips} />
      <Tip
        focused={focus.row === 'tip'}
        kicker="Предложение на сейчас"
        title="Продолжить Plex"
        receipt="6 из последних 7 вечеров в это время"
        action="OK, открыть"
      />
      <Row title="Комната" hint="Home Assistant">
        <Tile focused={f('room', 0)} icon="cable" label="HDMI 1" status={state.hdmi ? 'приставка включена' : 'приставка выключена'} state={state.hdmi ? 'on' : 'off'} />
        <Tile focused={f('room', 1)} icon="lightbulb" label="Свет" status={state.lights ? '3 лампы · включено' : '3 лампы · выключено'} state={state.lights ? 'on' : 'off'} />
        <Tile focused={f('room', 2)} icon="clapperboard" label="Кино" status="затемнит гостиную" />
        <Tile focused={f('room', 3)} icon="power" label="Выключить всё" status={state.armed ? 'нажмите OK ещё раз' : 'свет, приставка, звук'} state={state.armed ? 'armed' : 'off'} />
      </Row>
      <Row title="Полка" hint="обновлено в 18:00">
        <Tile focused={f('shelf', 0)} icon="film" label="Фильмы" status="тренды сегодня" />
        <Tile focused={f('shelf', 1)} icon="tv" label="Сериалы" status="серия 4, осталось 23 мин" />
        <Tile focused={f('shelf', 2)} icon="play" label="Недосмотрено" status="3 позиции" />
        <Tile focused={f('shelf', 3)} icon="history" label="Недавние" status="за 7 дней" />
      </Row>
      <Row title="Библиотека">
        <Tile focused={f('library', 0)} icon="house" label="Все приложения" />
        <Tile focused={f('library', 1)} icon="settings" label="Настройки" />
        <Tile focused={f('library', 2)} icon="sun-moon" label="Калибровка стены" status="пройти заново" />
        <Tile focused={f('library', 3)} icon="bell" label="Журнал" status="сообщения и ответы" />
      </Row>
    </div>
  );
}
