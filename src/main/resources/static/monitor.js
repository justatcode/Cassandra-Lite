'use strict';
const byId = id => document.getElementById(id);
const samples = [];
const time = ms => new Date(ms).toLocaleTimeString();
function percent(data, key) {
  const value = data[key + '_percent'] ?? data[key + 'Percent'];
  if (!Number.isFinite(value)) throw Error('Missing metric');
  return value;
}
function plot(timestamp, cpu) {
  const last = samples.at(-1);
  if (!last || last.timestamp !== timestamp) samples.push({timestamp, cpu});
  if (samples.length > 60) samples.shift();
  const coords = samples.map((s,i) => [46 + 706*i/Math.max(1,samples.length-1),148-1.36*s.cpu]);
  byId('line').setAttribute('points',coords.join(' '));
  const [x,y] = coords.at(-1);
  const point = byId('point');
  point.setAttribute('cx',x);
  point.setAttribute('cy',y);
  point.setAttribute('r',4);
  byId('start').textContent = time(samples[0].timestamp);
  byId('end').textContent = samples.length > 1 ? time(timestamp) : '';
  byId('window').textContent = samples.length === 1 ? 'First sample' : samples.length+' samples';
}
async function load(path) {
  const response = await fetch('/api/v1/'+path,{cache:'no-store',signal:AbortSignal.timeout(4500)});
  if (!response.ok) throw Error(path);
  return response.json();
}
async function extras() {
  const [ai,history] = await Promise.allSettled([load('alerts/advice'),load('alerts/history?limit=5')]);
  const info = ai.value;
  const latest = info?.latest;
  const state = String(info?.status || '').toLowerCase();
  let note = 'Advisor unavailable on this server.';
  if (info && typeof info.enabled === 'boolean') {
    if (!info.enabled) note = 'AI advice is disabled.';
    else if (state === 'pending') note = 'Waiting for advice…';
    else if (state === 'error') note = 'The last request for advice failed.';
    else if (state === 'ready' && latest?.advice) {
      const date = latest.triggered_at ?? latest.triggeredAt;
      note = [latest.metric, date && new Date(date).toLocaleString(), latest.advice,
              'Advice only. Check the alert status before acting.'].filter(Boolean).join(' · ');
    } else note = 'Waiting for the next alert.';
  }
  byId('advice').textContent = note;
  const events = history.value?.events;
  const list = byId('events');
  if (!Array.isArray(events) || !events.length) {
    list.textContent = Array.isArray(events) ? 'No events recorded today.' : 'Alert history unavailable.';
    return;
  }
  list.replaceChildren(...events.slice(0,5).map(e => {
    const row = document.createElement('div');
    const type = e.event_type ?? e.eventType;
    row.className = type === 'RESOLVED' ? 'resolved' : 'high';
    row.textContent = [time(e.event_timestamp ?? e.eventTimestamp),e.node_id ?? e.nodeId,
      e.metric,type,e.value+'%'].filter(Boolean).join(' · ');
    return row;
  }));
}
async function refresh() {
  if (byId('refresh').disabled) return;
  byId('refresh').disabled = true;
  const status = byId('status');
  const extraData = extras();
  try {
    const [metrics,config,alerts] = await Promise.all(['metrics','config','alerts'].map(load));
    const timestamp = typeof metrics.timestamp === 'number' ?
      metrics.timestamp * (metrics.timestamp < 1e11 ? 1000 : 1) : Date.parse(metrics.timestamp);
    if (!Number.isFinite(timestamp) || !Array.isArray(alerts)) throw Error('Invalid response');
    const cards = ['CPU','Memory','Disk','Swap'].map(label => {
      const key = label.toLowerCase();
      const value = percent(metrics,key), limit = percent(config,key);
      const card = document.createElement('article');
      if (value >= limit) card.className = 'high';
      card.innerHTML = '<b></b><strong></strong><progress max="100"></progress><div></div>';
      card.querySelector('b').textContent = label;
      card.querySelector('strong').textContent = value.toFixed(1)+'%';
      const bar = card.querySelector('progress');
      bar.value = value;
      bar.setAttribute('aria-label',label);
      card.querySelector('div').textContent = (value >= limit ? 'High · ' : '')+'Limit '+limit+'%';
      return card;
    });
    byId('cards').replaceChildren(...cards);
    plot(timestamp,percent(metrics,'cpu'));
    byId('count').textContent = '('+alerts.length+')';
    byId('alerts').replaceChildren(...alerts.map(a => {
      const item = document.createElement('div');
      item.textContent = a.message || a.metric+' reached '+a.value+'%';
      return item;
    }));
    if (!alerts.length) byId('alerts').innerHTML = '<p>✓ All monitored resources are below their limits.</p>';
    const stale = Date.now()-timestamp > 30000;
    status.className = stale ? 'error' : '';
    status.textContent = (stale ? 'Sample over 30 seconds old' : 'Connected')+' · Last sample '+time(timestamp);
  } catch {
    status.className = 'error';
    status.textContent = 'Update failed. Any readings shown are from the last successful refresh. Retrying…';
    byId('count').textContent = '';
    byId('alerts').textContent = 'Current alert status unavailable.';
  } finally {
    await extraData;
    byId('refresh').disabled = false;
  }
}
byId('refresh').onclick = refresh;
refresh();
setInterval(refresh,5000);
