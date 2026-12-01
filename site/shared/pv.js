/* PayVault site: shared data layer, launch dropdown and page content.
   Every template loads this file, then draws its own hero from PV.state and the PV events.

   Data: if the page is served by com.payvault.web.SiteServer, it polls /api/snapshot every 2 s,
   which reads the real accounts (MySQL or wallet.dat). Otherwise it runs a labelled demo. */
(function () {
  'use strict';
  const PV = (window.PV = {});

  // ------------------------------------------------------------ formatting
  const fmt2 = new Intl.NumberFormat('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  const fmt0 = new Intl.NumberFormat('en-IN', { maximumFractionDigits: 0 });
  PV.money = (n) => '₹' + fmt2.format(n);
  PV.money0 = (n) => '₹' + fmt0.format(Math.round(n));
  PV.time = (iso) => {
    const d = new Date(iso);
    return isNaN(d) ? '' : d.toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit', second: '2-digit' });
  };
  PV.date = (iso) => {
    const d = new Date(iso);
    return isNaN(d) ? '' : d.toLocaleDateString('en-GB', { day: '2-digit', month: 'short' });
  };
  PV.esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  PV.reduced = matchMedia('(prefers-reduced-motion: reduce)').matches;

  // ------------------------------------------------------------ events
  const listeners = {};
  PV.on = (ev, fn) => { (listeners[ev] = listeners[ev] || []).push(fn); if (ev === 'snapshot' && PV.state.accounts.length) fn(PV.state); };
  function emit(ev, data) { (listeners[ev] || []).forEach((fn) => { try { fn(data); } catch (e) { console.error(e); } }); }

  PV.state = { live: false, storage: 'demo', gui: false, accounts: [], transactions: [], updated: null };
  const seen = new Set();
  let first = true;

  function txKey(t) { return t.account + '#' + t.id; }

  function apply(snap) {
    const fresh = [];
    for (const t of snap.transactions) {
      const k = txKey(t);
      if (!seen.has(k)) { seen.add(k); if (!first) fresh.push(t); }
    }
    PV.state = { ...snap, updated: new Date() };
    emit('snapshot', PV.state);
    fresh.reverse().forEach((t) => {
      emit('tx', t);
      if (t.type === 'TRANSFER_OUT' && t.counterparty) emit('transfer', { from: t.account, to: t.counterparty, amount: t.amount, time: t.time });
      else if (t.type !== 'TRANSFER_IN') emit('flow', { account: t.account, type: t.type, amount: t.amount, credit: t.credit, time: t.time });
    });
    if (fresh.length) lastEventAt = Date.now();
    first = false;
  }

  // ------------------------------------------------------------ idle replay (live mode)
  // Live data only moves when someone makes a transaction. While nothing new arrives,
  // replay the latest real transfers as animations so the scene stays alive.
  // Balances are not touched; the source line says it is a replay.
  let lastEventAt = Date.now(), replayIndex = 0;
  PV.replaying = false;
  setInterval(() => {
    if (!PV.state.live || PV.reduced || document.hidden) { PV.replaying = false; return; }
    if (Date.now() - lastEventAt < 6000) { PV.replaying = false; return; }
    const recent = PV.state.transactions.filter((t) => t.type !== 'TRANSFER_IN').slice(0, 12);
    if (!recent.length) return;
    const t = recent[replayIndex++ % recent.length];
    if (!PV.replaying) { PV.replaying = true; emit('snapshot', PV.state); }
    if (t.type === 'TRANSFER_OUT' && t.counterparty) emit('transfer', { from: t.account, to: t.counterparty, amount: t.amount, time: t.time, replay: true });
    else emit('flow', { account: t.account, type: t.type, amount: t.amount, credit: t.credit, time: t.time, replay: true });
  }, 3200);

  // ------------------------------------------------------------ live polling
  const canFetch = location.protocol === 'http:' || location.protocol === 'https:';
  let demoTimer = null;

  PV.serverUp = false;
  PV.serverError = null;
  async function poll() {
    PV.serverUp = false;
    PV.serverError = null;
    try {
      const r = await fetch('/api/snapshot', { cache: 'no-store' });
      PV.serverUp = true;
      if (!r.ok) {
        let msg = 'HTTP ' + r.status;
        try { msg = (await r.json()).error || msg; } catch (_) { /* not JSON */ }
        PV.serverError = msg;
        throw new Error(msg);
      }
      PV.serverError = null;
      const snap = await r.json();
      if (!PV.state.live && demoTimer) { clearInterval(demoTimer); demoTimer = null; seen.clear(); first = true; }
      apply(snap);
      setTimeout(poll, 2000);
    } catch (e) {
      if (!demoTimer) startDemo(); else emit('snapshot', PV.state);
      setTimeout(poll, PV.serverUp ? 4000 : 8000);
    }
  }

  // ------------------------------------------------------------ demo mode
  const DEMO = [
    ['C001', 'Ritesh', 'Current', 2000], ['C002', 'Manan', 'Current', 10000], ['C003', 'Aryan', 'Current', 21000],
    ['S001', 'Aman', 'Savings', 2916.67], ['S002', 'Shreesh', 'Savings', 12538.33], ['S003', 'Nandini', 'Savings', 20100],
    ['S004', 'Kashvi', 'Savings', 30000],
  ];
  let demo = null;
  function withdrawable(a) { return a.type === 'Savings' ? Math.max(0, a.balance - 1000) : a.balance + 5000; }
  function startDemo() {
    let id = 100;
    const now = Date.now();
    demo = {
      accounts: DEMO.map(([no, holder, type, balance]) => ({ no, holder, type, balance, frozen: false, locked: false, transactions: 3 })),
      transactions: [],
    };
    const add = (account, type, amount, counterparty, note, t) =>
      demo.transactions.unshift({ account, id: ++id, type, amount, credit: /DEPOSIT|IN|INTEREST/.test(type), counterparty, note, time: new Date(t).toISOString().slice(0, 19) });
    DEMO.forEach(([no, , , bal], i) => add(no, 'DEPOSIT', bal, null, 'Opening Balance', now - (40 - i) * 3600e3));
    add('S001', 'TRANSFER_OUT', 2000, 'S002', null, now - 600e3);
    add('S002', 'TRANSFER_IN', 2000, 'S001', null, now - 600e3);
    add('S002', 'TRANSFER_OUT', 1000, 'C003', null, now - 120e3);
    add('C003', 'TRANSFER_IN', 1000, 'S002', null, now - 120e3);
    const snap = () => ({ live: false, storage: 'demo', gui: false, accounts: demo.accounts.map((a) => ({ ...a, withdrawable: withdrawable(a) })), transactions: demo.transactions.slice(0, 40) });
    apply(snap());
    if (PV.reduced) return;
    demoTimer = setInterval(() => {
      const accs = demo.accounts;
      const stamp = new Date().toISOString().slice(0, 19);
      if (Math.random() < 0.82) {
        const from = accs[Math.floor(Math.random() * accs.length)];
        const options = accs.filter((a) => a !== from);
        const to = options[Math.floor(Math.random() * options.length)];
        const amounts = [250, 500, 750, 1000, 1500, 2000, 2500, 3200, 4000];
        const ok = amounts.filter((x) => x <= withdrawable(from));
        if (!ok.length) return;
        const amt = ok[Math.floor(Math.random() * ok.length)];
        from.balance = +(from.balance - amt).toFixed(2); to.balance = +(to.balance + amt).toFixed(2);
        from.transactions++; to.transactions++;
        add(from.no, 'TRANSFER_OUT', amt, to.no, null, stamp);
        add(to.no, 'TRANSFER_IN', amt, from.no, null, stamp);
      } else {
        const a = accs[Math.floor(Math.random() * accs.length)];
        const amt = [500, 1000, 2000][Math.floor(Math.random() * 3)];
        a.balance = +(a.balance + amt).toFixed(2); a.transactions++;
        add(a.no, 'DEPOSIT', amt, null, 'Cash deposit', stamp);
      }
      apply(snap());
    }, 3400);
  }

  PV.start = function () {
    if (PV._started) return; PV._started = true;
    if (canFetch) poll(); else startDemo();
  };

  // ------------------------------------------------------------ launch dropdown
  const APPS = {
    console: { title: 'Console app', sub: 'com.payvault.Main · opens a terminal window', cmd: 'mvn compile exec:java' },
    gui: { title: 'JavaFX app', sub: 'com.payvault.ui.fx.FxLauncher · opens the login window', cmd: 'mvn javafx:run' },
  };
  const ICON = {
    console: '<svg viewBox="0 0 24 24" aria-hidden="true"><rect x="2.5" y="4" width="19" height="16" rx="2" fill="none" stroke="currentColor" stroke-width="1.6"/><path d="M6.5 9l3 3-3 3M12 15.5h5" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/></svg>',
    gui: '<svg viewBox="0 0 24 24" aria-hidden="true"><rect x="2.5" y="4" width="19" height="16" rx="2" fill="none" stroke="currentColor" stroke-width="1.6"/><path d="M2.5 8.5h19" stroke="currentColor" stroke-width="1.6"/><rect x="6" y="11.5" width="5" height="5" rx="1" fill="currentColor" opacity=".9"/><path d="M13.5 12.5h4.5M13.5 15.5h3" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"/></svg>',
  };
  let launchId = 0;
  PV.mountLaunchers = function (root = document) {
    root.querySelectorAll('[data-pv-launch]:not([data-ready])').forEach((host) => {
      host.dataset.ready = '1';
      const id = 'pvl' + ++launchId;
      const label = host.dataset.label || 'Run PayVault';
      host.classList.add('pv-launch');
      host.innerHTML =
        `<button class="pv-launch-toggle" type="button" aria-expanded="false" aria-controls="${id}">` +
        `<span class="pv-launch-dot" aria-hidden="true"></span><span>${PV.esc(label)}</span><span class="pv-chev" aria-hidden="true"></span></button>` +
        `<div class="pv-launch-panel" id="${id}" role="region" aria-label="Start PayVault"><div class="pv-launch-inner">` +
        Object.entries(APPS).map(([k, a]) =>
          `<button class="pv-app" type="button" data-app="${k}"><span class="pv-app-ic">${ICON[k]}</span>` +
          `<span class="pv-app-txt"><b>${a.title}</b><small>${a.sub}</small></span><span class="pv-app-go" aria-hidden="true">↗</span></button>`).join('') +
        `<p class="pv-launch-status" aria-live="polite"></p></div></div>`;
      const toggle = host.querySelector('.pv-launch-toggle');
      const status = host.querySelector('.pv-launch-status');
      const panel = host.querySelector('.pv-launch-panel');
      const inner = host.querySelector('.pv-launch-inner');
      const fit = () => { panel.style.height = host.classList.contains('open') ? inner.offsetHeight + 'px' : '0px'; };
      const setOpen = (open) => { host.classList.toggle('open', open); toggle.setAttribute('aria-expanded', open); fit(); };
      if ('ResizeObserver' in window) new ResizeObserver(fit).observe(inner);   // grows smoothly when a status message appears
      toggle.addEventListener('click', (e) => { e.stopPropagation(); setOpen(!host.classList.contains('open')); });
      document.addEventListener('click', (e) => { if (!host.contains(e.target)) setOpen(false); });
      document.addEventListener('keydown', (e) => { if (e.key === 'Escape') setOpen(false); });
      host.querySelectorAll('.pv-app').forEach((btn) => btn.addEventListener('click', async () => {
        const app = btn.dataset.app;
        if (!PV.serverUp) {
          status.className = 'pv-launch-status warn';
          status.innerHTML = `A web page can't start Java by itself. Start the site server first: in IntelliJ, open <code>com.payvault.web.SiteServer</code>, click ▶, then open <code>http://localhost:8080</code>. Or run <code>${APPS[app].cmd}</code> in the project folder.`;
          return;
        }
        btn.classList.add('busy'); status.className = 'pv-launch-status'; status.textContent = 'Starting the ' + APPS[app].title + '…';
        try {
          const r = await fetch('/api/launch?app=' + app, { method: 'POST' });
          const j = await r.json();
          if (!r.ok) throw new Error(j.error || 'HTTP ' + r.status);
          status.className = 'pv-launch-status ok';
          status.textContent = j.started
            ? (app === 'gui' ? 'The JavaFX login window is opening. Log in as S001 / 1234.' : 'A PayVault console window is opening.')
            : (j.message || 'Already running.');
        } catch (err) {
          status.className = 'pv-launch-status warn'; status.textContent = err.message;
        } finally { btn.classList.remove('busy'); }
      }));
      PV.on('snapshot', (s) => { host.classList.toggle('is-live', PV.serverUp); host.querySelector('[data-app="gui"]').classList.toggle('running', !!s.gui); });
    });
  };

  // ------------------------------------------------------------ live bits shared by all pages
  function bindLive() {
    PV.on('snapshot', (s) => {
      const total = s.accounts.reduce((t, a) => t + a.balance, 0);
      document.querySelectorAll('[data-live="accounts"]').forEach((e) => (e.textContent = s.accounts.length));
      document.querySelectorAll('[data-live="total"]').forEach((e) => (e.textContent = PV.money0(total)));
      document.querySelectorAll('[data-live="txcount"]').forEach((e) => (e.textContent = s.accounts.reduce((t, a) => t + (a.transactions || 0), 0)));
      const source = s.live ? 'Live from ' + s.storage + (PV.replaying ? ' · replaying recent transfers until a new one arrives' : ' · updates every 2 s')
        : PV.serverError ? 'Demo data · server is up, but the data could not be read: is MySQL running?'
        : 'Demo data · start SiteServer for live data';
      document.querySelectorAll('[data-live="source"]').forEach((e) => (e.textContent = source));
      document.querySelectorAll('[data-live="mode"]').forEach((e) => { e.textContent = s.live ? 'LIVE' : 'DEMO'; e.classList.toggle('is-live', s.live); });
      const last = s.transactions.find((t) => t.type === 'TRANSFER_OUT');
      document.querySelectorAll('[data-live="last"]').forEach((e) => (e.textContent = last ? `${last.account} → ${last.counterparty} · ${PV.money(last.amount)}` : 'No transfers yet'));
      renderLedger(s);
    });
  }

  function typeLabel(t) { return { TRANSFER_OUT: 'Transfer out', TRANSFER_IN: 'Transfer in', DEPOSIT: 'Deposit', WITHDRAWAL: 'Withdrawal', INTEREST: 'Interest' }[t] || t; }
  let ledgerKeys = new Set();
  function renderLedger(s) {
    document.querySelectorAll('[data-pv-ledger]').forEach((host) => {
      const rows = s.transactions.slice(0, 12).map((t) => {
        const k = txKey(t), isNew = ledgerKeys.size && !ledgerKeys.has(k);
        return `<tr class="${isNew ? 'new' : ''}"><td class="m">${PV.date(t.time)} ${PV.time(t.time)}</td><td><b>${PV.esc(t.account)}</b></td>` +
          `<td>${typeLabel(t.type)}</td><td class="amt ${t.credit ? 'cr' : 'dr'}">${t.credit ? '+' : '−'}${PV.money(t.amount)}</td>` +
          `<td>${PV.esc(t.counterparty || '')}</td><td class="note">${PV.esc(t.note || '')}</td></tr>`;
      }).join('');
      host.innerHTML = `<table><thead><tr><th>Time</th><th>Account</th><th>Type</th><th class="amt">Amount</th><th>With</th><th>Note</th></tr></thead><tbody>${rows}</tbody></table>`;
    });
    ledgerKeys = new Set(s.transactions.slice(0, 12).map(txKey));
  }

  // ------------------------------------------------------------ page content (same story on every template)
  PV.content = function () {
    return `
<div class="pv-method reveal" aria-label="The project in numbers">
  <div><b data-count="13">13</b><span>syllabus units used</span></div>
  <div><b data-count="19">19</b><span>recorded design decisions</span></div>
  <div><b data-count="2">2</b><span>front ends, one engine</span></div>
  <div><b data-live="accounts">7</b><span>accounts in the vault now</span></div>
</div>

<section class="pv-chapter reveal" id="problem">
  <span class="pv-label">01 — The problem</span>
  <h2>Money must never <em>vanish.</em></h2>
  <p>Moving ₹500 takes two steps: take it out of one account, put it into another. If the program stops between the two, the money is gone. A real bank also has to refuse bad input, frozen accounts, wrong PINs and limits, and keep a record of every attempt.</p>
  <div class="pv-stats3">
    <div><b>₹50,000</b><span>daily transfer limit per account</span></div>
    <div><b>3 PINs</b><span>wrong in a row lock the account</span></div>
    <div><b>₹0</b><span>lost when a transfer crashes halfway (rollback)</span></div>
  </div>
</section>

<section class="pv-chapter reveal" id="built">
  <span class="pv-label">02 — What we built</span>
  <h2>One engine, <em>two front ends,</em> two kinds of storage.</h2>
  <p>Every rule lives in the model, once. The console and the JavaFX app only ask the service layer to do things, and the service never knows whether the data is in a file or in MySQL.</p>
  <ol class="pv-layers">
    <li><i>UI</i><div><b>Console · JavaFX</b><span>reads input, shows results and errors; no money rules here</span></div></li>
    <li><i>Service</i><div><b>WalletService · AuthService</b><span>finds accounts, runs each operation, saves, writes the logs</span></div></li>
    <li><i>Model</i><div><b>Account · Savings · Current</b><span>refuses anything that breaks a rule, before a rupee moves</span></div></li>
    <li><i>DAO</i><div><b>AccountDAO interface</b><span>FileAccountDAO (serialization) or JdbcAccountDAO (MySQL)</span></div></li>
  </ol>
</section>

<section class="pv-chapter reveal" id="rules">
  <span class="pv-label">03 — The rules</span>
  <h2>Eight rules, <em>enforced in one place.</em></h2>
  <div class="pv-rules">
    <div><b>Savings minimum</b><span>₹1,000 must stay in the account</span></div>
    <div><b>Current overdraft</b><span>the balance may go down to −₹5,000</span></div>
    <div><b>Daily limit</b><span>₹50,000 sent per account per day</span></div>
    <div><b>PIN lock</b><span>3 wrong PINs; only the bank can unlock</span></div>
    <div><b>Amounts</b><span>positive, at most 2 decimals, BigDecimal</span></div>
    <div><b>No self-transfer</b><span>S001 can't pay S001</span></div>
    <div><b>Frozen accounts</b><span>can neither send nor receive</span></div>
    <div><b>Interest</b><span>4% a year on Savings, once a month</span></div>
  </div>
</section>

<section class="pv-chapter reveal" id="transfer">
  <span class="pv-label">04 — A transfer, step by step</span>
  <h2>Check everything first. <em>Then</em> move the money.</h2>
  <ol class="pv-steps">
    <li><b>Validate the amount</b><span>positive, two decimals at most</span><code>InvalidAmountException</code></li>
    <li><b>Find both accounts</b><span>and refuse paying yourself</span><code>AccountNotFoundException</code></li>
    <li><b>Frozen?</b><span>sender and receiver</span><code>AccountFrozenException</code></li>
    <li><b>Today's limit</b><span>what was sent today + this amount</span><code>DailyLimitExceededException</code></li>
    <li><b>Enough money?</b><span>each account type decides its own limit</span><code>InsufficientBalanceException</code></li>
    <li><b>Debit, credit, record</b><span>in MySQL: one transaction, commit or rollback</span><code>commit()</code></li>
  </ol>
</section>

<section class="pv-chapter reveal" id="ledger">
  <span class="pv-label">05 — The ledger, live</span>
  <h2>Every movement, <em>as it happens.</em></h2>
  <p class="pv-source"><span class="pv-mode" data-live="mode">DEMO</span> <span data-live="source">Demo data</span></p>
  <div class="pv-ledger" data-pv-ledger></div>
</section>

<section class="pv-chapter reveal" id="units">
  <span class="pv-label">06 — Under the hood</span>
  <h2>The whole syllabus, <em>in one bank.</em></h2>
  <div class="pv-units">
    <div><i>U3–4</i><b>OOP</b><span>abstract Account, overloading, a static nested Builder, an interface</span></div>
    <div><i>U6</i><b>Exceptions</b><span>a checked WalletException tree; unchecked for bugs</span></div>
    <div><i>U7</i><b>Collections</b><span>HashMap, TreeMap, ArrayDeque, Comparator, Optional</span></div>
    <div><i>U8–9</i><b>Files</b><span>serialized wallet, statements, CSV import, backups</span></div>
    <div><i>U10</i><b>Logging</b><span>wallet.log, and security.log through a Filter</span></div>
    <div><i>U11</i><b>JDBC</b><span>PreparedStatement, commit/rollback, a stored procedure</span></div>
    <div><i>U12</i><b>JavaFX</b><span>lifecycle, all five layouts, modal stages, CSS</span></div>
    <div><i>U13</i><b>Events</b><span>handlers, listeners, validation, alerts, dialogs</span></div>
  </div>
</section>

<section class="pv-chapter pv-run reveal" id="run">
  <span class="pv-label">07 — Run it</span>
  <h2>Open the vault <em>yourself.</em></h2>
  <p>Both apps use the same accounts you see on this page. Make a transfer in the JavaFX app and watch it appear here within two seconds.</p>
  <div class="pv-run-row"><div data-pv-launch data-label="Start PayVault"></div>
  <div class="pv-logins"><span>Demo logins</span><b>S001 · 1234</b><b>C001 · 4321</b></div></div>
</section>`;
  };

  // ------------------------------------------------------------ reveal + count-up
  PV.reveal = function () {
    const els = document.querySelectorAll('.reveal');
    if (PV.reduced || !('IntersectionObserver' in window)) { els.forEach((e) => e.classList.add('in')); return; }
    const io = new IntersectionObserver((entries) => entries.forEach((en) => {
      if (!en.isIntersecting) return;
      en.target.classList.add('in'); io.unobserve(en.target);
      en.target.querySelectorAll('[data-count]').forEach((b) => {
        const end = +b.dataset.count; const t0 = performance.now();
        const step = (t) => { const k = Math.min(1, (t - t0) / 900); b.textContent = Math.round(end * (1 - Math.pow(1 - k, 3))); if (k < 1) requestAnimationFrame(step); };
        requestAnimationFrame(step);
      });
    }), { threshold: 0.15 });
    els.forEach((e) => io.observe(e));
  };

  // ------------------------------------------------------------ boot
  PV.init = function (opts = {}) {
    const main = document.querySelector('[data-pv-content]');
    if (main) main.innerHTML = PV.content();
    PV.mountLaunchers();
    bindLive();
    PV.reveal();
    PV.start();
  };
})();
