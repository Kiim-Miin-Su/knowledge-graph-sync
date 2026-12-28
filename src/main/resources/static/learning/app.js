'use strict';

const DAY = 864e5;
const STALE_DAYS = 2;
const COACH_EVERY = 7;
const WEEKS = 10;
const FEW_CHATS = 6;
const MANY_TOPICS = 10;
const STAGES = ['explained', 'practiced'];
const STAGE = { explained: '설명', practiced: '실습' };
const STAGE_COLOR = { explained: 'var(--explained)', practiced: 'var(--practiced)' };
const TOOL = { CLAUDE: 'Claude Code', CODEX: 'Codex' };
const STATUS = { PROPOSED: '시작 전', STARTED: '진행 중', DONE: '끝냄', SKIPPED: '건너뜀', MISSED: '시작 안 함' };
const PROGRESS = { WORKED: '진행', DONE: '끝냄', SKIPPED: '건너뜀' };

const $ = id => document.getElementById(id);
const escape = text => String(text).replace(/[&<>"']/g, c => `&#${c.charCodeAt(0)};`);
const list = (items, tag = 'ol') => `<${tag}>${items.map(item => `<li>${escape(item)}</li>`).join('')}</${tag}>`;

// 날짜는 Mac의 달력 날짜(YYYY-MM-DD)다. 시간대가 섞이지 않게 날수로 바꿔 센다.
const toDays = date => Date.parse(`${date}T00:00:00Z`) / DAY;
const today = () => { const now = new Date(); return Date.UTC(now.getFullYear(), now.getMonth(), now.getDate()) / DAY; };
const shortDate = date => { const [, month, day] = date.split('-').map(Number); return `${month}/${day}`; };
const shortDays = days => { const date = new Date(days * DAY); return `${date.getUTCMonth() + 1}/${date.getUTCDate()}`; };
const passed = days => (days <= 0 ? '오늘' : `${days}일째`);

/** 앞말의 받침에 맞는 조사를 붙인다. */
function particle(word, withFinal, withoutFinal) {
  const code = word.charCodeAt(word.length - 1) - 0xac00;
  return word + (code >= 0 && code < 11172 && code % 28 ? withFinal : withoutFinal);
}

function notice(text) {
  $('notice').textContent = text;
  $('notice').hidden = false;
}

async function start() {
  const response = await fetch('/learning/data', { headers: { Accept: 'application/json' } });
  if (response.status === 401) return notice('로그인이 끝났습니다. Mac에서 kg learning open을 다시 실행해 주세요.');
  if (response.status === 204) return notice('아직 Mac에서 받은 결과가 없습니다. Mac에서 kg learning send를 실행해 주세요.');
  if (!response.ok) return notice(`결과를 읽지 못했습니다 (HTTP ${response.status}).`);
  const { receivedAt, snapshot } = await response.json();
  const received = new Date(receivedAt);
  $('as-of').textContent = `나의 학습 코칭 · ${received.toLocaleString('ko-KR', { dateStyle: 'long', timeStyle: 'short' })}에 Mac에서 받음`;
  const quiet = Math.floor((Date.now() - received) / DAY);
  if (quiet >= STALE_DAYS) notice(`Mac에서 ${quiet}일 동안 새 결과가 오지 않았습니다. Mac에서 kg learning status를 확인해 주세요.`);
  $('content').hidden = false;
  showCoach(snapshot);
  showHistory(snapshot);
  showGoals(snapshot);
  showRecent(snapshot);
}

/* 추천과 후보 */

const isOpen = coaching => coaching.status === 'PROPOSED' || coaching.status === 'STARTED';

function reason({ topic, rule, mentions, openQuestions }) {
  switch (rule) {
    case 'MENTIONED_NOT_PRACTICED': return `최근 30일에 ${mentions}번 다뤘지만 직접 해 본 기록이 없습니다.`;
    case 'EXPLAINED_NOT_PRACTICED': return '내 말로 설명했지만 직접 해 본 기록이 없습니다.';
    case 'QUESTION_OPEN': return `답을 얻지 못한 질문이 ${openQuestions}개 있습니다.`;
    default: return `목표로 정했지만 최근 30일에 ${particle(topic, '을', '를')} 다룬 기록이 없습니다.`;
  }
}

function showCoach({ coachings, candidates }) {
  const coaching = coachings.find(isOpen);
  const others = candidates.filter(candidate => candidate.topic !== coaching?.topic);
  $('candidates-title').textContent = coaching ? '다른 후보' : '프로그램이 찾은 후보';
  $('candidates').innerHTML = others.map(candidate =>
    `<li><b>${escape(candidate.topic)}</b><span class="muted small">${escape(reason(candidate))}</span></li>`).join('')
    || '<li class="muted">지금은 후보가 없습니다.</li>';
  if (!coaching) {
    $('coach-title').textContent = candidates.length ? '다음 추천을 기다리고 있습니다' : '추천할 주제가 아직 없습니다';
    const next = Math.max(today(), ...coachings.map(({ pickedOn }) => toDays(pickedOn) + COACH_EVERY));
    $('coach-body').innerHTML = `<p>${candidates.length
      ? `Mac의 Claude Code가 한 주에 한 번 후보 중 하나를 고릅니다. 다음 추천은 ${next === today() ? '오늘' : shortDays(next)}부터 받을 수 있습니다.`
      : '개념을 등록하고 노트를 쓰면 여기에 추천이 나옵니다.'}</p>`;
    return;
  }
  const { by, pickedOn, topic, title, why, steps, doneWhen, status } = coaching;
  const sentence = `내 노트에서 ${topic} 관련 노트와 코칭 노트 ‘${title}’을 찾아 읽고 같이 진행하자.`
    + ' 답을 먼저 알려 주지 말고 한 단계씩 물어봐 줘. 끝나면 결과를 내가 직접 정리하게 도와줘.';
  $('coach-meta').textContent = [topic, STATUS[status], passed(today() - toDays(pickedOn)), `${TOOL[by]}가 ${shortDate(pickedOn)}에 고름`].join(' · ');
  $('coach-title').textContent = title;
  $('coach-body').innerHTML = `<p>${escape(why)}</p>${list(steps)}<p><b>끝나는 기준</b> ${escape(doneWhen)}</p>
    <button class="primary" id="copy">AI와 시작할 문장 복사</button>
    <p class="muted small" id="sentence" hidden>${escape(sentence)}</p>
    <div class="commands"><p class="muted small">진행은 Obsidian의 코칭 노트에 적거나 Mac에서 명령으로 남깁니다.</p>
    <p><code>kg learning log "한 것"</code> <code>kg learning done "결과"</code> <code>kg learning skip "이유"</code></p></div>`;
  $('copy').onclick = async () => {
    $('sentence').hidden = false;
    try {
      await navigator.clipboard.writeText(sentence);
      $('copy').textContent = '복사했습니다';
    } catch {
      getSelection().selectAllChildren($('sentence'));
      $('copy').textContent = '아래 문장을 복사해 주세요';
    }
  };
}

/* 지금까지의 코칭 */

function showHistory({ coachings, records }) {
  const count = status => coachings.filter(coaching => coaching.status === status).length;
  const parts = ['DONE', 'STARTED', 'PROPOSED', 'SKIPPED', 'MISSED'].filter(count).map(status => `${STATUS[status]} ${count(status)}개`);
  $('history-summary').textContent = coachings.length ? `추천 ${coachings.length}개 중 ${parts.join(', ')}` : '첫 추천을 받으면 여기에 쌓입니다.';
  const ordered = coachings.map((coaching, order) => ({ ...coaching, order }))
    .sort((a, b) => b.pickedOn.localeCompare(a.pickedOn) || b.order - a.order);
  $('history').innerHTML = ordered.map(({ pickedOn, topic, title, why, steps, doneWhen, status, log }) => {
    const last = log.at(-1);
    const until = isOpen({ status }) ? today() : toDays(last?.date ?? pickedOn);
    const chats = records.filter(({ chat, topics, date }) =>
      chat && topics.includes(topic) && toDays(date) >= toDays(pickedOn) && toDays(date) <= until).length;
    const ended = (status === 'DONE' || status === 'SKIPPED') && last.date !== pickedOn ? ` ~ ${shortDate(last.date)}` : '';
    const events = [`${shortDate(pickedOn)} 추천`, ...log.map(({ date, type }) => `${shortDate(date)} ${PROGRESS[type]}`)];
    return `<details><summary><span class="when muted number">${shortDate(pickedOn)}${ended}</span>
      <span><b>${escape(title)}</b> <span class="muted small">${escape(topic)}</span></span>
      <span class="status ${status === 'DONE' || status === 'STARTED' ? '' : 'quiet'}">${status === 'MISSED' && last ? '멈춤' : STATUS[status]}</span></summary>
      <div class="detail"><p class="number">${events.join(' · ')}</p>
      ${chats ? `<p>이 기간에 ${escape(topic)} 주제로 AI와 ${chats}번 대화했습니다.</p>` : ''}
      <p>${escape(why)}</p>${list(steps)}<p><b>끝나는 기준</b> ${escape(doneWhen)}</p></div></details>`;
  }).join('');
}

/* 목표와 근거 */

/** 주제마다 단계별로 처음 근거를 남긴 날. */
function firstEvidence(records) {
  const found = new Map();
  for (const record of records) {
    for (const stage of STAGES) {
      for (const topic of record[stage]) {
        const dates = found.get(topic) ?? {};
        if (!dates[stage] || record.date < dates[stage]) dates[stage] = record.date;
        found.set(topic, dates);
      }
    }
  }
  return found;
}

const furthest = dates => STAGES.findLast(stage => dates?.[stage]);
const colorOf = dates => STAGE_COLOR[furthest(dates)] ?? 'var(--none)';
const legend = items => items.map(([name, color]) => `<span><i style="background:${color}"></i>${name}</span>`).join('');

function showGoals({ topics, records }) {
  const goals = topics.filter(topic => topic.goal);
  const evidence = firstEvidence(records);
  $('goals-section').hidden = !goals.length;
  const practiced = goals.filter(({ name }) => evidence.get(name)?.practiced).length;
  $('goals-title').textContent = `목표 ${goals.length}개 중 ${practiced}개를 직접 해 봤습니다`;
  $('goals').innerHTML = `<thead><tr><th scope="col">목표</th>${STAGES.map(stage => `<th scope="col">${STAGE[stage]}</th>`).join('')}</tr></thead><tbody>${
    goals.map(({ name }) => `<tr><th scope="row">${escape(name)}</th>${STAGES.map(stage => {
      const date = evidence.get(name)?.[stage];
      return `<td>${date ? `<span class="cell number ${stage}">${shortDate(date)}</span>` : '<span class="muted" aria-label="근거 없음">–</span>'}</td>`;
    }).join('')}</tr>`).join('')}</tbody>`;
  const chats = records.filter(({ chat }) => chat).length;
  const plain = records.filter(({ chat, explained, practiced }) => !chat && !explained.length && !practiced.length).length;
  $('not-counted').textContent = `단계로 세지 않은 기록: AI 대화 ${chats}개, 설명이나 해 본 것을 적지 않은 노트 ${plain}개`;
  $('weeks-legend').innerHTML = legend(STAGES.map(stage => [STAGE[stage], STAGE_COLOR[stage]]));

  const weeks = Array.from({ length: WEEKS }, (_, i) => ({ from: today() - (WEEKS - 1 - i) * 7 - 6, explained: 0, practiced: 0 }));
  for (const record of records) {
    const week = weeks[WEEKS - 1 - Math.floor((today() - toDays(record.date)) / 7)];
    if (week) for (const stage of STAGES) week[stage] += record[stage].length ? 1 : 0;
  }
  new ResizeObserver(() => drawWeeks(weeks)).observe($('weeks'));
}

function drawWeeks(weeks) {
  const svg = $('weeks');
  const { clientWidth: width, clientHeight: height } = svg;
  if (!width) return;
  const left = 22, base = height - 26;
  const most = Math.max(4, ...weeks.map(week => week.explained + week.practiced));
  const unit = (base - 14) / most, step = (width - left) / WEEKS, bar = Math.min(24, step * .6);
  const gap = Math.max(1, Math.ceil(most / 4));
  let drawing = '';
  for (let value = 0; value <= most; value += gap) {
    const y = base - value * unit;
    drawing += `<line x1="${left}" x2="${width}" y1="${y}" y2="${y}" stroke="var(--line)"/><text x="0" y="${y + 4}">${value}</text>`;
  }
  weeks.forEach((week, i) => {
    const x = left + step * i + (step - bar) / 2;
    const label = `${shortDays(week.from)}부터 한 주, ${STAGES.map(stage => `${STAGE[stage]} ${week[stage]}`).join(', ')}`;
    let y = base;
    drawing += `<g tabindex="0" role="img" aria-label="${label}"><rect x="${left + step * i}" y="0" width="${step}" height="${base}" fill="transparent"/>`;
    for (const stage of STAGES) {
      if (!week[stage]) continue;
      y -= week[stage] * unit;
      drawing += `<rect x="${x}" y="${y}" width="${bar}" height="${week[stage] * unit - 2}" rx="2" fill="${STAGE_COLOR[stage]}"/>`;
    }
    drawing += '</g>';
    if (i % (width < 420 ? 3 : 2) === 1) drawing += `<text x="${x + bar / 2}" y="${height - 6}" text-anchor="middle">${shortDays(week.from)}</text>`;
  });
  svg.innerHTML = drawing;
  for (const group of svg.querySelectorAll('g')) describe(group, () => group.getAttribute('aria-label').replace(', ', '\n'));
}

/* 최근 주제와 AI 대화 */

function showRecent({ topics, records }) {
  const evidence = firstEvidence(records);
  const topicOf = new Map(topics.map(topic => [topic.name, topic]));
  const pairs = countPairs(records);
  const near = name => pairs.filter(({ a, b }) => a === name || b === name).map(({ a, b }) => (a === name ? b : a));
  const state = { days: 30, topic: null, allChats: false };
  let places = null, placedWidth = 0;

  $('legend').innerHTML = `<span>가장 멀리 간 단계</span>${legend([['근거 없음', 'var(--none)'], ...STAGES.map(stage => [STAGE[stage], STAGE_COLOR[stage]])])}`;
  const inRange = () => records.filter(({ date }) => today() - toDays(date) < state.days);

  function counts() {
    const found = new Map(topics.map(({ name }) => [name, { all: 0, chats: 0 }]));
    for (const { chat, topics: names } of inRange()) {
      for (const name of names) {
        found.get(name).all++;
        if (chat) found.get(name).chats++;
      }
    }
    return found;
  }

  function details(name, { all, chats }) {
    const stage = furthest(evidence.get(name));
    return `${name}: ${all}번\nAI 대화 ${chats}, 노트 ${all - chats}\n${stage ? `${STAGE[stage]} 근거 있음` : '아직 근거 없음'}`;
  }

  function choose(name, source) {
    state.topic = state.topic === name ? null : name;
    state.allChats = false;
    $('tip').style.opacity = 0;
    render();
    [...document.querySelectorAll(source)].find(element => element.dataset.topic === name)?.focus({ preventScroll: true });
  }

  function drawGraph(found) {
    const svg = $('graph');
    const { clientWidth: width, clientHeight: height } = svg;
    if (!width) return;
    if (placedWidth !== width) {
      places = placeTopics(topics, pairs, width, height);
      placedWidth = width;
    }
    const most = Math.max(1, ...[...found.values()].map(({ all }) => all));
    const shown = state.topic && new Set([state.topic, ...near(state.topic)]);
    svg.setAttribute('viewBox', `0 0 ${width} ${height}`);
    svg.innerHTML = pairs.map(({ a, b, count }) => {
      const from = places.get(a), to = places.get(b);
      const faint = state.topic && a !== state.topic && b !== state.topic;
      return `<line x1="${from.x}" y1="${from.y}" x2="${to.x}" y2="${to.y}" stroke="var(--none)" stroke-width="${Math.min(5, .8 + count * .8)}" opacity="${faint ? .1 : .55}"/>`;
    }).join('') + [...places.values()].map(({ name, x, y }) => {
      const { all } = found.get(name);
      const radius = all ? 6 + 16 * Math.sqrt(all / most) : 4;
      return `<g tabindex="0" role="button" aria-pressed="${state.topic === name}" data-topic="${escape(name)}" class="${shown && !shown.has(name) ? 'dim' : ''}">
        <circle cx="${x}" cy="${y}" r="22" fill="transparent"/><circle cx="${x}" cy="${y}" r="${radius}" fill="${colorOf(evidence.get(name))}" stroke="var(--bg)" stroke-width="2"/>
        <text x="${x}" y="${y + radius + 15}">${escape(name)}</text></g>`;
    }).join('');
    for (const group of svg.querySelectorAll('g')) {
      const name = group.dataset.topic, linked = near(name);
      group.setAttribute('aria-label', details(name, found.get(name)));
      describe(group, () => details(name, found.get(name)) + (linked.length ? `\n연결: ${linked.join(', ')}` : ''));
      group.onclick = () => choose(name, '#graph g');
      group.onkeydown = event => {
        if (event.key !== 'Enter' && event.key !== ' ') return;
        event.preventDefault();
        choose(name, '#graph g');
      };
    }
  }

  function render() {
    const found = counts();
    const ranked = [...found].filter(([, { all }]) => all).sort((a, b) => b[1].all - a[1].all || a[0].localeCompare(b[0], 'ko'));
    const most = ranked[0]?.[1].all;

    $('range').innerHTML = [7, 30, 90].map(days => `<button data-days="${days}" aria-pressed="${days === state.days}">${days}일</button>`).join('');
    for (const button of $('range').children) {
      button.onclick = () => {
        state.days = Number(button.dataset.days);
        state.allChats = false;
        render();
        $('range').querySelector('[aria-pressed=true]').focus();
      };
    }
    $('recent-title').textContent = ranked.length ? `최근 ${state.days}일에는 ${particle(ranked[0][0], '을', '를')} 가장 많이 다뤘습니다` : `최근 ${state.days}일에는 다룬 주제가 없습니다`;
    const bare = ranked.filter(([name, { all }]) => all > 1 && topicOf.get(name).goal && !furthest(evidence.get(name))).map(([name]) => name);
    $('recent-summary').textContent = bare.length ? `${bare.join(', ')}: 자주 다뤘지만 아직 남긴 근거가 없는 목표입니다.` : '';

    const rest = ranked.length - MANY_TOPICS;
    $('bars').innerHTML = ranked.slice(0, MANY_TOPICS).map(([name, { all }]) =>
      `<button class="topic" data-topic="${escape(name)}" aria-pressed="${state.topic === name}"><span>${escape(name)}</span>
       <i style="width:${all / most * 100}%;background:${colorOf(evidence.get(name))}"></i><span class="number">${all}</span></button>`).join('')
      + (rest > 0 ? `<p class="muted small">그 밖의 주제 ${rest}개</p>` : '');
    for (const button of $('bars').querySelectorAll('button')) {
      const name = button.dataset.topic;
      describe(button, () => details(name, found.get(name)));
      button.onclick = () => choose(name, '#bars button');
    }
    drawGraph(found);

    const chats = inRange().filter(({ chat, topics: names }) => chat && (!state.topic || names.includes(state.topic)))
      .sort((a, b) => b.date.localeCompare(a.date));
    const questions = chats.reduce((sum, { chat }) => sum + chat.openQuestions, 0);
    $('chats-title').textContent = `${state.topic ?? '최근'} AI 대화 ${chats.length}개${questions ? `, 답을 얻지 못한 질문 ${questions}개` : ''}`;
    $('clear').hidden = !state.topic;
    $('chats').innerHTML = chats.slice(0, state.allChats ? undefined : FEW_CHATS).map(({ date, topics: names, chat: { tool, openQuestions } }) =>
      `<div class="chat"><span class="muted number">${shortDate(date)}</span><span class="muted">${TOOL[tool]}</span>
       <span>${escape(names.join(', ')) || '<span class="muted">등록한 개념 없음</span>'}</span><span>${openQuestions ? `<b class="small">답 없는 질문 ${openQuestions}개</b>` : ''}</span></div>`).join('')
      || '<p class="muted">이 기간에는 대화가 없습니다.</p>';
    $('more').hidden = state.allChats || chats.length <= FEW_CHATS;
    $('more').textContent = `${chats.length - FEW_CHATS}개 더 보기`;
  }

  $('more').onclick = () => { state.allChats = true; render(); };
  $('clear').onclick = () => { state.topic = null; render(); };
  render();
  new ResizeObserver(() => { if ($('graph').clientWidth !== placedWidth) drawGraph(counts()); }).observe($('graph'));
}

/** 같은 기록에 함께 나온 두 주제와 그 횟수. */
function countPairs(records) {
  const found = new Map();
  for (const { topics } of records) {
    topics.forEach((first, i) => topics.slice(i + 1).forEach(second => {
      const [a, b] = [first, second].sort();
      const key = JSON.stringify([a, b]);
      found.set(key, { a, b, count: (found.get(key)?.count ?? 0) + 1 });
    }));
  }
  return [...found.values()];
}

/** 같은 분야는 가까이, 이어진 주제는 당기고, 이름은 겹치지 않게 자리를 잡는다. 같은 자료면 늘 같은 자리다. */
function placeTopics(topics, pairs, width, height) {
  const areas = [...new Set(topics.map(({ area }) => area))];
  const nodes = topics.map(({ name, area }, i) => {
    const home = width * (areas.indexOf(area) + .5) / areas.length, angle = i * 2.4;
    return { name, home, space: Math.max(58, name.length * 13 + 10), x: home + Math.cos(angle) * 50, y: height / 2 + Math.sin(angle) * height / 4 };
  });
  const at = new Map(nodes.map(node => [node.name, node]));
  const steps = 500;
  for (let step = 0; step < steps; step++) {
    const heat = 1 - step / steps;
    for (const node of nodes) {
      node.dx = (node.home - node.x) * .03;
      node.dy = (height / 2 - node.y) * .025;
    }
    eachPair(nodes, (p, q) => {
      const dx = p.x - q.x || .1, dy = p.y - q.y || .1;
      const push = 216 / Math.max(dx * dx + dy * dy, 200);
      p.dx += dx * push; p.dy += dy * push; q.dx -= dx * push; q.dy -= dy * push;
    });
    for (const { a, b } of pairs) {
      const p = at.get(a), q = at.get(b), dx = q.x - p.x, dy = q.y - p.y;
      const length = Math.hypot(dx, dy) || 1, pull = (length - 95) / length * .045;
      p.dx += dx * pull; p.dy += dy * pull; q.dx -= dx * pull; q.dy -= dy * pull;
    }
    for (const node of nodes) { node.x += node.dx * heat; node.y += node.dy * heat; }
    eachPair(nodes, (p, q) => {
      const overX = (p.space + q.space) / 2 - Math.abs(p.x - q.x), overY = 64 - Math.abs(p.y - q.y);
      if (overX <= 0 || overY <= 0) return;
      if (overX / 2 < overY) { const move = overX / 2 * Math.sign(p.x - q.x || 1); p.x += move; q.x -= move; }
      else { const move = overY / 2 * Math.sign(p.y - q.y || 1); p.y += move; q.y -= move; }
    });
    for (const node of nodes) {
      node.x = Math.min(width - node.space / 2 - 2, Math.max(node.space / 2 + 2, node.x));
      node.y = Math.min(height - 44, Math.max(26, node.y));
    }
  }
  return at;
}

function eachPair(nodes, visit) {
  for (let i = 0; i < nodes.length; i++) for (let j = i + 1; j < nodes.length; j++) visit(nodes[i], nodes[j]);
}

/** 마우스를 올리거나 키보드로 고르면 설명을 보여 준다. */
function describe(element, text) {
  const tip = $('tip');
  const show = event => {
    tip.textContent = text();
    const box = element.getBoundingClientRect();
    const x = event.clientX || box.left + box.width / 2, y = event.clientY || box.top;
    tip.style.left = `${Math.min(Math.max(8, x + 14), innerWidth - tip.offsetWidth - 8)}px`;
    tip.style.top = `${y - tip.offsetHeight - 12 < 8 ? y + 18 : y - tip.offsetHeight - 12}px`;
    tip.style.opacity = 1;
  };
  const hide = () => { tip.style.opacity = 0; };
  element.onpointermove = show;
  element.onfocus = show;
  element.onpointerleave = hide;
  element.onblur = hide;
}

start().catch(() => notice('화면을 그리지 못했습니다. 새로 고침해도 같으면 서버의 로그를 확인해 주세요.'));
