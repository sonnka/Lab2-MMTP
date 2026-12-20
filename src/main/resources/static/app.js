'use strict';

const state = {
  scenarios: [],
  current: null,
  greedy: null,
  plan: null,
  step: 0,
  series: null,
};

const $ = (id) => document.getElementById(id);
const esc = (s) => String(s ?? '').replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));

function num(v) {
  if (v === null || v === undefined || Number.isNaN(v)) return '';
  return Number.isInteger(v) ? String(v) : String(+Number(v).toFixed(4));
}
function sec(v) {
  const [m, e] = Number(v).toExponential(3).split('e');
  const exp = Number(e);
  return `${m}E${exp < 0 ? '-' : '+'}${String(Math.abs(exp)).padStart(2, '0')}`;
}
const fx = (v, d = 4) => Number(v).toFixed(d);
const varName = (i, j) => (i + 1 > 9 || j + 1 > 9) ? `x${i + 1},${j + 1}` : `x${i + 1}${j + 1}`;

async function api(method, url, body) {
  const res = await fetch('/api' + url, {
    method,
    headers: body ? { 'Content-Type': 'application/json' } : {},
    body: body ? JSON.stringify(body) : undefined,
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(data.error || `HTTP ${res.status}`);
  return data;
}

let toastTimer;
function toast(msg, error = false) {
  const t = $('toast');
  t.textContent = msg;
  t.className = 'toast show' + (error ? ' error' : '');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { t.className = 'toast'; }, 3500);
}

async function guarded(fn) {
  try {
    return await fn();
  } catch (e) {
    toast(e.message, true);
    return undefined;
  }
}

function parseNum(text) {
  const v = Number(String(text).trim().replace(',', '.'));
  if (String(text).trim() === '' || Number.isNaN(v)) throw new Error('Введіть число');
  return v;
}

document.querySelectorAll('#tabs button').forEach((b) => b.addEventListener('click', () => openTab(b.dataset.tab)));

function openTab(name) {
  document.querySelectorAll('#tabs button').forEach((b) => b.classList.toggle('active', b.dataset.tab === name));
  document.querySelectorAll('.tab').forEach((s) => s.classList.toggle('active', s.id === 'tab-' + name));
  if (name === 'steps') guarded(ensureSteps);
  if (name === 'experiments') guarded(loadSeriesHistory);
  if (name === 'database') guarded(loadDb);
}

async function loadScenarios(selectId) {
  state.scenarios = await api('GET', '/scenarios');
  const sel = $('scenarioSelect');
  sel.innerHTML = state.scenarios.map((s) => `<option value="${s.id}">${esc(s.name)}</option>`).join('');
  const id = selectId ?? state.current?.id ?? state.scenarios[0]?.id;
  if (id !== undefined && state.scenarios.some((s) => s.id === id)) {
    sel.value = id;
    await loadScenario(id);
  } else if (state.scenarios.length) {
    sel.value = state.scenarios[0].id;
    await loadScenario(state.scenarios[0].id);
  } else {
    state.current = null;
    renderData();
  }
}

async function loadScenario(id) {
  const changed = state.current?.id !== id;
  state.current = await api('GET', '/scenarios/' + id);
  if (changed) resetResults();
  renderScenarioList();
  renderData();
}

function resetResults() {
  state.greedy = null;
  state.plan = null;
  state.step = 0;
  $('greedyStatus').textContent = 'Натисніть «Розв\'язати жадібним алгоритмом».';
  $('greedyDetails').textContent = 'Принцип жадібності: на кожному кроці обирається клітинка з найменшими питомими витратами '
    + 'c_ij серед ще не розглянутих і завантажується максимально можливо: x_ij = min(залишок ресурсу i; незадоволена потреба роботи j).';
  renderAlloc($('greedyTable'), null, {});
  renderAlloc($('simplexTable'), null, {});
  $('simplexDetails').textContent = '';
  $('simplexStatus').textContent = 'Двофазний симплекс-метод зі штучним базисом використовується як еталон оптимального значення Z*.';
}

function renderScenarioList() {
  $('scenarioList').innerHTML = state.scenarios.map((s) => `
    <li data-id="${s.id}" class="${s.id === state.current?.id ? 'active' : ''}">
      <div>${esc(s.name)}</div>
      <div class="meta">ID ${s.id} · ${s.resources} × ${s.works}${s.seriesOrder ? ' · варіант серії ' + s.seriesOrder : ''}</div>
    </li>`).join('');
  $('scenarioList').querySelectorAll('li').forEach((li) => li.addEventListener('click', () => guarded(async () => {
    $('scenarioSelect').value = li.dataset.id;
    await loadScenario(Number(li.dataset.id));
  })));
}

$('scenarioSelect').addEventListener('change', (e) => guarded(() => loadScenario(Number(e.target.value))));

async function afterDataChange(message) {
  await loadScenarios(state.current?.id);
  resetResults();
  if (message) toast(message);
}

function renderData() {
  const d = state.current;
  if (!d) {
    ['resourcesTable', 'worksTable', 'costTable'].forEach((id) => { $(id).innerHTML = ''; });
    $('modelText').textContent = '';
    return;
  }
  $('scenarioIdHint').textContent = `(SCENARIOS, ID = ${d.id})`;
  $('scName').value = d.name;
  $('scUnit').value = d.unit || '';
  $('scDescription').value = d.description || '';

  $('resourcesTable').innerHTML = `<tr><th>i</th><th>Ресурс (виконавець)</th><th>b<sub>i</sub></th><th>ID</th><th></th></tr>`
    + d.resources.map((r) => `<tr>
        <td class="idx">${r.orderNo}</td>
        <td><input data-kind="resource" data-id="${r.id}" data-field="name" value="${esc(r.name)}"></td>
        <td><input class="num" data-kind="resource" data-id="${r.id}" data-field="value" value="${num(r.capacity)}"></td>
        <td class="idx">${r.id}</td>
        <td class="actions"><button class="small danger" data-del="resource" data-id="${r.id}">Видалити</button></td>
      </tr>`).join('');
  $('worksTable').innerHTML = `<tr><th>j</th><th>Робота (об'єкт)</th><th>a<sub>j</sub></th><th>ID</th><th></th></tr>`
    + d.works.map((w) => `<tr>
        <td class="idx">${w.orderNo}</td>
        <td><input data-kind="work" data-id="${w.id}" data-field="name" value="${esc(w.name)}"></td>
        <td><input class="num" data-kind="work" data-id="${w.id}" data-field="value" value="${num(w.demand)}"></td>
        <td class="idx">${w.id}</td>
        <td class="actions"><button class="small danger" data-del="work" data-id="${w.id}">Видалити</button></td>
      </tr>`).join('');

  let html = '<tr><th>Ресурси \\ Роботи</th>' + d.works.map((w) => `<th>${esc(w.name)}</th>`).join('') + '</tr>';
  d.resources.forEach((r, i) => {
    html += `<tr><td class="rowhead">${esc(r.name)}</td>`
      + d.works.map((w, j) => `<td><input data-res="${r.id}" data-work="${w.id}" value="${num(d.costs[i][j])}"></td>`).join('')
      + '</tr>';
  });
  $('costTable').innerHTML = html;

  $('modelText').textContent = d.model || 'Додайте хоча б один ресурс і одну роботу.';
  const v = $('validation');
  if (d.errors.length === 0) {
    v.className = 'validation ok';
    v.textContent = `✔ Дані коректні. Змінних: ${d.resources.length}·${d.works.length} = ${d.variables}; `
      + `обмежень: ${d.resources.length} + ${d.works.length} = ${d.constraints}; Σb = ${num(d.totalCapacity)} ≥ Σa = ${num(d.totalDemand)}.`;
  } else {
    v.className = 'validation bad';
    v.textContent = '✖ ' + d.errors.join('; ');
  }

  document.querySelectorAll('#resourcesTable input, #worksTable input').forEach((inp) => {
    inp.addEventListener('change', () => guarded(() => saveRow(inp.dataset.kind, Number(inp.dataset.id))));
  });
  document.querySelectorAll('button[data-del]').forEach((b) => b.addEventListener('click', () => guarded(async () => {
    const kind = b.dataset.del;
    await api('DELETE', `/${kind === 'resource' ? 'resources' : 'works'}/${b.dataset.id}`);
    await afterDataChange(`${kind === 'resource' ? 'Ресурс' : 'Роботу'} ID ${b.dataset.id} видалено з БД (разом із коефіцієнтами c_ij)`);
  })));
  document.querySelectorAll('#costTable input').forEach((inp) => inp.addEventListener('change', () => guarded(async () => {
    await api('PUT', '/coefficients', { resourceId: Number(inp.dataset.res), workId: Number(inp.dataset.work), cost: parseNum(inp.value) });
    await afterDataChange('Коефіцієнт c_ij збережено в БД');
  })));
}

async function saveRow(kind, id) {
  const table = kind === 'resource' ? '#resourcesTable' : '#worksTable';
  const name = document.querySelector(`${table} input[data-id="${id}"][data-field="name"]`).value;
  const value = parseNum(document.querySelector(`${table} input[data-id="${id}"][data-field="value"]`).value);
  if (kind === 'resource') {
    await api('PUT', '/resources/' + id, { name, capacity: value });
    await afterDataChange(`Ресурс ID ${id} оновлено в БД`);
  } else {
    await api('PUT', '/works/' + id, { name, demand: value });
    await afterDataChange(`Роботу ID ${id} оновлено в БД`);
  }
}

$('addResource').addEventListener('click', () => guarded(async () => {
  const name = $('newResourceName').value.trim() || `A${state.current.resources.length + 1}`;
  const r = await api('POST', `/scenarios/${state.current.id}/resources`, { name, capacity: parseNum($('newResourceCap').value) });
  $('newResourceName').value = '';
  await afterDataChange(`Ресурс «${name}» додано в БД (RESOURCES, ID ${r.id}) з рядком коефіцієнтів c = 0`);
}));

$('addWork').addEventListener('click', () => guarded(async () => {
  const name = $('newWorkName').value.trim() || `B${state.current.works.length + 1}`;
  const r = await api('POST', `/scenarios/${state.current.id}/works`, { name, demand: parseNum($('newWorkDem').value) });
  $('newWorkName').value = '';
  await afterDataChange(`Роботу «${name}» додано в БД (WORKS, ID ${r.id}) зі стовпцем коефіцієнтів c = 0`);
}));

$('saveScenario').addEventListener('click', () => guarded(async () => {
  await api('PUT', '/scenarios/' + state.current.id,
    { name: $('scName').value, unit: $('scUnit').value, description: $('scDescription').value });
  await afterDataChange('Постановку задачі збережено в БД');
}));

$('createScenario').addEventListener('click', () => guarded(async () => {
  const name = $('newScenarioName').value.trim();
  if (!name) throw new Error('Вкажіть назву сценарію');
  const r = await api('POST', '/scenarios', { name, unit: $('newScenarioUnit').value.trim(), description: '' });
  $('newScenarioName').value = '';
  $('newScenarioUnit').value = '';
  await loadScenarios(r.id);
  toast(`Сценарій «${name}» створено в БД (SCENARIOS, ID ${r.id})`);
}));

$('deleteScenario').addEventListener('click', () => guarded(async () => {
  const d = state.current;
  await api('DELETE', '/scenarios/' + d.id);
  state.current = null;
  await loadScenarios();
  toast(`Сценарій «${d.name}» видалено з БД разом із пов'язаними даними`);
}));

function renderAlloc(table, d, opts) {
  if (!d) { table.innerHTML = ''; return; }
  const x = opts.x;
  const n = d.resources.length;
  const m = d.works.length;
  const isDecided = (i, j) => x && (!opts.decided || opts.decided.has(`${i},${j}`));
  let html = '<tr><th>Ресурси \\ Роботи</th>' + d.works.map((w) => `<th>${esc(w.name)}</th>`).join('')
    + '<th>Обмеження за ресурсами</th></tr>';
  let z = 0;
  const received = new Array(m).fill(0);
  for (let i = 0; i < n; i++) {
    html += `<tr><td class="rowhead">${esc(d.resources[i].name)}</td>`;
    let used = 0;
    for (let j = 0; j < m; j++) {
      const c = d.costs[i][j];
      let cls = 'pending';
      let content = `${varName(i, j)} <span class="cost">(${num(c)})</span>`;
      if (isDecided(i, j)) {
        const v = x[i][j];
        used += v;
        received[j] += v;
        z += c * v;
        cls = Math.abs(v) > 1e-9 ? 'positive' : 'zero';
        content = opts.editable
          ? `<input data-i="${i}" data-j="${j}" value="${num(v)}"><span class="cost">(${num(c)})</span>`
          : `${num(v)} <span class="cost">(${num(c)})</span>`;
      }
      if (opts.current && opts.current[0] === i && opts.current[1] === j) cls = 'current';
      html += `<td class="${cls}">${content}</td>`;
    }
    const over = x && !opts.decided && used > d.resources[i].capacity + 1e-9;
    html += `<td class="total ${over ? 'violation' : ''}">${num(used)} (${num(d.resources[i].capacity)})</td></tr>`;
  }
  html += '<tr><td class="rowhead">Обмеження за роботами</td>';
  for (let j = 0; j < m; j++) {
    const under = x && !opts.decided && received[j] + 1e-9 < d.works[j].demand;
    html += `<td class="total ${under ? 'violation' : ''}">${num(received[j])} (${num(d.works[j].demand)})</td>`;
  }
  html += `<td class="total"><b>Z = ${num(z)}</b></td></tr>`;
  table.innerHTML = html;
  if (opts.editable) {
    table.querySelectorAll('input').forEach((inp) => inp.addEventListener('change', () => guarded(async () => {
      state.plan[Number(inp.dataset.i)][Number(inp.dataset.j)] = parseNum(inp.value);
      await recalcPlan();
    })));
  }
}

async function runGreedy() {
  const d = state.current;
  const r = await api('POST', `/scenarios/${d.id}/greedy`);
  state.greedy = { ...r, scenarioId: d.id };
  state.plan = r.x.map((row) => row.slice());
  state.step = 0;
  renderGreedy(r, true);
  toast(`Результат збережено в БД: EXPERIMENTS ID ${r.experimentId}, ${d.variables} записів SOLUTION_VALUES`);
}

function renderGreedy(view, fromAlgorithm) {
  const d = state.current;
  const g = state.greedy;
  renderAlloc($('greedyTable'), d, { x: state.plan, editable: true });
  const unit = d.unit ? ' ' + d.unit : '';
  $('greedyStatus').textContent = `Z = ${num(view.objective)}${unit}   |   час обчислення: ${sec(g.timeSec)} с `
    + `(середнє з ${g.runs} запусків)   |   ${view.feasible ? 'план допустимий' : 'план НЕ допустимий'}   |   `
    + `БД: EXPERIMENTS ID ${g.experimentId}`;
  const checks = view.violations.length ? '\n  • ' + view.violations.join('\n  • ')
    : 'усі обмеження за ресурсами та роботами виконано.';
  $('greedyDetails').textContent = `${fromAlgorithm ? 'План, отриманий жадібним алгоритмом' : 'План, змінений вручну'}:\n`
    + `  ${view.nonZero || 'усі x_ij = 0'};  решта x_ij = 0.\n\nЦільова функція:\n  ${view.expansion}\n\n`
    + `Перевірка обмежень: ${checks}\n\nСтатус: ${fromAlgorithm ? g.status : 'перевірка довільного плану'}. `
    + `Кількість кроків алгоритму: ${g.iterations} (кожна клітинка розглядається рівно один раз).`;
}

async function recalcPlan() {
  if (!state.greedy) { await runGreedy(); return; }
  const r = await api('POST', `/scenarios/${state.current.id}/objective`, { x: state.plan });
  renderGreedy(r, false);
}

$('runGreedy').addEventListener('click', () => guarded(runGreedy));
$('recalcPlan').addEventListener('click', () => guarded(() => {
  document.querySelectorAll('#greedyTable input').forEach((inp) => {
    state.plan[Number(inp.dataset.i)][Number(inp.dataset.j)] = parseNum(inp.value);
  });
  return recalcPlan();
}));
$('restorePlan').addEventListener('click', () => {
  if (!state.greedy) return;
  state.plan = state.greedy.x.map((row) => row.slice());
  renderGreedy(state.greedy, true);
});

async function ensureSteps() {
  if (!state.current) return;
  if (!state.greedy || state.greedy.scenarioId !== state.current.id) await runGreedy();
  showStep(state.step);
}

function showStep(k) {
  const g = state.greedy;
  const d = state.current;
  const steps = g.steps;
  state.step = Math.max(0, Math.min(k, steps.length));
  const n = d.resources.length;
  const m = d.works.length;
  const x = Array.from({ length: n }, () => new Array(m).fill(0));
  const decided = new Set();
  for (let s = 0; s < state.step; s++) {
    x[steps[s].row][steps[s].col] = steps[s].amount;
    decided.add(`${steps[s].row},${steps[s].col}`);
  }
  const cur = state.step > 0 ? steps[state.step - 1] : null;
  renderAlloc($('stepTable'), d, { x, decided, current: cur ? [cur.row, cur.col] : null });

  const unit = d.unit ? ' ' + d.unit : '';
  if (!cur) {
    $('stepStatus').textContent = `Початковий стан (крок 0 з ${steps.length})   |   Z = 0`;
    $('stepExplanation').textContent = 'Усі змінні x_ij ще не визначені. Клітинки матриці витрат упорядковано за зростанням c_ij '
      + '(список праворуч) — у такому порядку алгоритм їх розглядатиме. На кожному кроці обрана клітинка отримує '
      + 'x_ij = min(залишок ресурсу; незадоволена потреба роботи), після чого рішення щодо неї вже не переглядається.';
  } else {
    const last = state.step === steps.length;
    $('stepStatus').textContent = `Крок ${state.step} з ${steps.length}: ${varName(cur.row, cur.col)} = ${num(cur.amount)}   |   `
      + `поточне Z = ${num(cur.objective)}${unit}${last ? '   |   кінцевий результат' : ''}`;
    $('stepExplanation').textContent = cur.explanation + (last
      ? `\n\nУсі клітинки розглянуто — це кінцевий результат роботи алгоритму. ${g.expansion}. ${g.status}.`
      : '');
  }
  $('stepOrder').innerHTML = '<li data-k="0">&nbsp;0. початковий стан</li>' + steps.map((s) =>
    `<li data-k="${s.number}">${String(s.number).padStart(2, '\u00a0')}. ${varName(s.row, s.col).padEnd(5, '\u00a0')} c = ${String(num(s.cost)).padEnd(6, '\u00a0')} → ${num(s.amount)}</li>`).join('');
  $('stepOrder').querySelectorAll('li').forEach((li) => {
    const kk = Number(li.dataset.k);
    li.classList.toggle('active', kk === state.step);
    li.classList.toggle('done', kk < state.step);
    li.addEventListener('click', () => showStep(kk));
  });
  $('stepFirst').disabled = $('stepPrev').disabled = state.step === 0;
  $('stepNext').disabled = $('stepLast').disabled = state.step === steps.length;
}

$('stepFirst').addEventListener('click', () => showStep(0));
$('stepPrev').addEventListener('click', () => showStep(state.step - 1));
$('stepNext').addEventListener('click', () => showStep(state.step + 1));
$('stepLast').addEventListener('click', () => showStep(Infinity));

$('runSimplex').addEventListener('click', () => guarded(async () => {
  const d = state.current;
  const r = await api('POST', `/scenarios/${d.id}/simplex`);
  renderAlloc($('simplexTable'), d, { x: r.x });
  const unit = d.unit ? ' ' + d.unit : '';
  if (!r.feasible) {
    $('simplexStatus').textContent = r.status;
    $('simplexDetails').textContent = r.status;
    return;
  }
  $('simplexStatus').textContent = `Z* = ${num(r.objective)}${unit}   |   ітерацій (півотів): ${r.iterations}   |   `
    + `час: ${sec(r.timeSec)} с (середнє з ${r.runs} запусків)   |   БД: EXPERIMENTS ID ${r.experimentId}`;
  const g = r.greedy;
  const verdict = Math.abs(g.delta) < 1e-9
    ? '✔ Жадібний алгоритм отримав оптимальне значення цільової функції (Z = Z*).'
    : `✖ Жадібний алгоритм НЕ отримав оптимуму: відхилення ΔZ = ${num(g.delta)}${unit} (${fx(g.deltaPercent, 2)} % від Z*).`;
  $('simplexDetails').textContent = `Симплекс-метод: ${r.nonZero};  ${r.expansion}\n`
    + `Жадібний алгоритм: ${g.nonZero};  ${g.expansion}\n\n${verdict}\n\n`
    + `Час: жадібний ${sec(g.timeSec)} с, симплекс ${sec(r.timeSec)} с — жадібний алгоритм швидший у ${fx(g.speedup, 1)} раза.`;
}));

function updateW2() {
  const w1 = Number($('w1').value.replace(',', '.'));
  $('w2Label').textContent = Number.isNaN(w1) ? '' : `w2 (економія часу) = ${fx(1 - w1, 2)}`;
}
$('w1').addEventListener('input', updateW2);
$('w1').addEventListener('change', () => guarded(async () => {
  updateW2();
  if (state.series) await showSeries(state.series.seriesId, parseNum($('w1').value));
}));

$('runSeries').addEventListener('click', () => guarded(async () => {
  const btn = $('runSeries');
  btn.disabled = true;
  $('seriesStatus').textContent = 'Виконуються обчислення…';
  try {
    const r = await api('POST', '/series', {
      runs: parseNum($('runs').value), warmup: parseNum($('warmup').value),
      simplexSource: $('simplexSource').value, wObjective: parseNum($('w1').value),
    });
    renderSeries(r);
    await loadSeriesHistory();
    toast(`Серію збережено в БД: EXPERIMENT_SERIES ID ${r.seriesId}`);
  } finally {
    btn.disabled = false;
  }
}));

async function showSeries(id, w) {
  const r = await api('GET', `/series/${id}${w !== undefined ? '?w=' + w : ''}`);
  renderSeries(r);
  await loadSeriesHistory();
}

function renderSeries(r) {
  state.series = r;
  $('w1').value = String(+r.wObjective.toFixed(4));
  updateW2();
  $('simplexSource').value = r.simplexSource;
  const src = r.simplexSource === 'LAB1' ? 'ЛР № 1 (MS Excel Solver)' : 'Java-реалізація';
  $('seriesStatus').textContent = `Серія ID ${r.seriesId} (${r.createdAt.slice(0, 19)}): час жадібного алгоритму — середнє з `
    + `${r.runs} запусків після ${r.warmup} прогрівальних; дані симплекс-методу: ${src}.`;
  $('t21').innerHTML = '<tr><th>№ екс-ту</th><th>Метод</th><th>Задача</th><th>Кількість змінних ЗЛП</th><th>Кількість обмежень</th>'
    + '<th>Результат ЦФ (ум. од.)</th><th>Час обчислення (sec)</th><th>Корисність результату</th></tr>'
    + r.rows.map((x) => `<tr><td>${x.number}</td><td class="left">${esc(x.method)}</td><td class="left">${esc(x.problem)}</td>`
      + `<td>${x.variables}</td><td>${x.constraints}</td><td>${num(x.objective)}</td><td>${sec(x.seconds)}</td>`
      + `<td>${fx(x.utility)}</td></tr>`).join('');
  $('t210').innerHTML = '<tr><th>№ екс-ту</th><th>Метод</th><th>Кількість змінних ЗЛП</th><th>Кількість обмежень</th>'
    + '<th>Виграш в оптимізації (ум. од.)</th><th>Економія часу (sec)</th><th>Корисність результату</th></tr>'
    + r.rows.map((x) => `<tr><td>${x.number}</td><td class="left">${esc(x.method)}</td><td>${x.variables}</td>`
      + `<td>${x.constraints}</td><td>${num(x.gain)}</td><td>${sec(x.saving)}</td><td>${fx(x.utility)}</td></tr>`).join('');
  $('tNorm').innerHTML = '<tr><th>№ екс-ту</th><th>Метод</th><th>Кількість змінних ЗЛП</th><th>Кількість обмежень</th>'
    + '<th>Виграш в оптимізації (нормований)</th><th>Економія часу (нормована)</th><th>Корисність U = w1·ĝ + w2·ŝ</th></tr>'
    + r.rows.map((x) => `<tr><td>${x.number}</td><td class="left">${esc(x.method)}</td><td>${x.variables}</td>`
      + `<td>${x.constraints}</td><td>${fx(x.gainNorm)}</td><td>${fx(x.savingNorm)}</td><td>${fx(x.utility)}</td></tr>`).join('');
  $('seriesSummary').textContent = r.summary;
}

async function loadSeriesHistory() {
  const list = await api('GET', '/series');
  $('seriesHistory').innerHTML = '<tr><th>ID</th><th>Дата і час</th><th>Запусків</th><th>Прогрів</th><th>Дані симплекс-методу</th><th>w1</th></tr>'
    + (list.length ? list.map((s) => `<tr class="selectable ${state.series?.seriesId === s.id ? 'selected' : ''}" data-id="${s.id}">`
      + `<td>${s.id}</td><td>${esc(s.createdAt.slice(0, 19))}</td><td>${s.runs}</td><td>${s.warmup}</td>`
      + `<td>${s.simplexSource === 'LAB1' ? 'ЛР № 1 (MS Excel Solver)' : 'Java-реалізація'}</td><td>${fx(s.wObjective, 2)}</td></tr>`).join('')
      : '<tr><td colspan="6">Серій ще немає</td></tr>');
  $('seriesHistory').querySelectorAll('tr.selectable').forEach((tr) =>
    tr.addEventListener('click', () => guarded(() => showSeries(Number(tr.dataset.id)))));
}

async function loadDb() {
  const o = await api('GET', '/db');
  $('dbTables').innerHTML = '<tr><th>Таблиця</th><th>Кількість рядків</th></tr>'
    + o.tables.map((t) => `<tr><td class="left">${t.name}</td><td>${t.rows}</td></tr>`).join('');
  $('dbFks').innerHTML = '<tr><th>Зовнішній ключ</th><th>Звідки</th><th>Куди</th><th>ON DELETE</th></tr>'
    + o.foreignKeys.map((f) => `<tr><td class="left">${f.name}</td><td class="left">${f.from}</td><td class="left">${f.to}</td><td>${f.onDelete}</td></tr>`).join('');
  const sel = $('dbTableSelect');
  if (!sel.options.length) {
    sel.innerHTML = o.tables.map((t) => `<option>${t.name}</option>`).join('');
  }
  await loadDbTable();
}

async function loadDbTable() {
  const r = await api('GET', '/db/tables/' + $('dbTableSelect').value);
  renderRows($('dbRows'), r);
}

function dbNum(v) {
  if (Number.isInteger(v)) return String(v);
  return Math.abs(v) < 0.001 ? sec(v) : String(+v.toPrecision(10));
}

function renderRows(table, r) {
  table.innerHTML = '<tr>' + r.columns.map((c) => `<th>${esc(c)}</th>`).join('') + '</tr>'
    + (r.rows.length ? r.rows.map((row) => '<tr>' + row.map((v) => `<td>${esc(v === null ? 'NULL' : (typeof v === 'number' ? dbNum(v) : v))}</td>`).join('') + '</tr>').join('')
      : `<tr><td colspan="${r.columns.length}">Немає рядків</td></tr>`);
}

$('dbTableSelect').addEventListener('change', () => guarded(loadDbTable));
$('dbRefresh').addEventListener('click', () => guarded(loadDb));
$('sqlRun').addEventListener('click', () => guarded(async () => {
  const r = await api('POST', '/db/query', { sql: $('sqlText').value });
  renderRows($('sqlResult'), r);
}));

guarded(() => loadScenarios());
