/*
 * Absolution Mesh — Gun.js + SEA bridge.
 *
 * Runs inside a hidden WebView (Android) or Node (tests). Kotlin talks to it with
 *   Mesh.cmd('{"op":"send","a":{...}}')
 * and receives events through AbxMesh.emit(json) (window.__meshEmit in tests).
 *
 * Graph layout
 *   absolution_rooms/<roomId>/<msgId>      public room message   (DM rooms: "dm:<a>_<b>", payload encrypted)
 *   absolution_reacts/<roomId>/<msgId|abs> "emoji\u0001name" ("" = removed)
 *   absolution_users/<abs_id>              {pub, epub, username, xp, aura}   → DM end-to-end keys
 *   absolution_accounts/<accountHash>      {pub, abs, xp, aura}             → Discover XP bars
 *   ~<pub>/profile                         signed: abs_id, username, avatar_url, aura_points, xp, badge
 *   ~<pub>/private/<key>                   SEA-encrypted: magin_memory, conversations, aura
 *   ~<pub>/vault/<itemId>                  SEA-encrypted Vault item (null = deleted)
 *   ~<pub>/magin_dm/<msgId>                SEA-encrypted MAGIN-X DM message
 */
(function () {
  var G = typeof window !== 'undefined' ? window : globalThis;
  var Gun = G.Gun, SEA = G.SEA || (G.Gun && G.Gun.SEA);

  var ROOMS = 'absolution_rooms', REACTS = 'absolution_reacts', USERS = 'absolution_users', ACCTS = 'absolution_accounts';
  var MAX_AGE_MS = 45 * 24 * 3600 * 1000;

  var gun = null, user = null, pair = null;
  var subs = {};          // roomId → {msgs, reacts, seen}
  var epubCache = {};     // abs → {epub, at}
  var weakKeys = {};      // roomId → key
  var liveUserSubs = false;
  var loginBusy = false;

  function emit(o) {
    try {
      var s = JSON.stringify(o);
      if (G.AbxMesh && G.AbxMesh.emit) G.AbxMesh.emit(s);
      else if (G.__meshEmit) G.__meshEmit(s);
    } catch (e) { /* ignore */ }
  }
  function log(m) { emit({ ev: 'log', m: String(m && m.message || m) }); }

  function connectedPeers() {
    if (!gun) return 0;
    var peers = (gun._ && gun._.opt && gun._.opt.peers) || {};
    var n = 0;
    Object.keys(peers).forEach(function (k) {
      var p = peers[k];
      var w = p && p.wire;
      if (w && (w.readyState === 1 || w.readyState === 'open')) n++;
    });
    return n;
  }

  function str(v, max) { return typeof v === 'string' ? v.slice(0, max || 4000) : (v == null ? null : String(v).slice(0, max || 4000)); }
  function num(v) { var n = +v; return isFinite(n) ? n : 0; }

  var Mesh = {};

  // ------------------------------------------------------------------ boot

  Mesh.init = function (a) {
    if (gun) { emit({ ev: 'ready', again: true }); return; }
    var opt = { peers: a.peers || [], axe: false };
    if (a.indexedDb !== false && typeof G.indexedDB !== 'undefined') {
      // localStorage tops out at ~5 MB (Gun answers "localStorage max!"), IndexedDB has room for years of chat.
      opt.localStorage = false;
      opt.radisk = true;
    } else {
      opt.localStorage = true;
    }
    if (a.file) opt.file = a.file; // node tests
    gun = Gun(opt);
    user = gun.user();
    setInterval(function () { emit({ ev: 'peers', n: connectedPeers() }); }, 6000);
    setTimeout(function () { emit({ ev: 'peers', n: connectedPeers() }); }, 2500);
    emit({ ev: 'ready' });
  };

  // ------------------------------------------------------------------ account (gun.user())

  function aliasExists(alias, cb) {
    var done = false;
    gun.get('~@' + alias).once(function (d) {
      if (done) return; done = true;
      cb(!!(d && Object.keys(d).some(function (k) { return k.charAt(0) === '~'; })));
    }, { wait: 2500 });
    setTimeout(function () { if (!done) { done = true; cb(false); } }, 4000);
  }

  Mesh.login = function (a) {
    var alias = a.alias, pass = a.pass, tries = 0;
    if (!alias || !pass) return emit({ ev: 'auth', ok: false, err: 'missing credentials' });
    if (pair) return authed();
    if (loginBusy) return; // one attempt at a time (two parallel creates would fork the account)
    loginBusy = true;

    function authed() {
      loginBusy = false;
      pair = user._.sea;
      emit({ ev: 'auth', ok: true, pub: pair.pub, epub: pair.epub });
      startUserStreams();
    }
    function fail(err) { loginBusy = false; emit({ ev: 'auth', ok: false, err: String(err || 'auth failed') }); }

    function attempt() {
      user.auth(alias, pass, function (ack) {
        if (!ack.err) return authed();
        aliasExists(alias, function (exists) {
          if (exists) {
            // The account is there but its keys haven't arrived yet — keep trying.
            if (++tries < 6) return setTimeout(attempt, 2000 * tries);
            return fail(ack.err);
          }
          // Only create while connected to the mesh, never offline: an offline create would fork the account.
          if (connectedPeers() === 0) {
            if (++tries < 8) return setTimeout(attempt, 4000);
            return fail('offline');
          }
          user.create(alias, pass, function (c) {
            if (c && c.err && !/already/i.test(c.err)) return fail(c.err);
            user.auth(alias, pass, function (ack2) { ack2.err ? fail(ack2.err) : authed(); });
          });
        });
      });
    }
    attempt();
  };

  Mesh.logout = function () {
    try { user.leave(); } catch (e) { /* ignore */ }
    pair = null;
    liveUserSubs = false;
    emit({ ev: 'auth', ok: false, err: 'signed out' });
  };

  function startUserStreams() {
    if (liveUserSubs || !pair) return;
    liveUserSubs = true;
    user.get('vault').map().on(function (e, id) {
      if (e === null) return emit({ ev: 'vaultDel', id: id });
      if (typeof e !== 'string') return;
      SEA.decrypt(e, pair).then(function (v) { if (v && typeof v === 'object') emit({ ev: 'vault', id: id, item: v }); });
    });
    user.get('magin_dm').map().on(function (e, id) {
      if (typeof e !== 'string') return;
      SEA.decrypt(e, pair).then(function (v) { if (v && typeof v === 'object' && v.id) emit({ ev: 'magin', m: v }); });
    });
  }

  /** One-shot account snapshot: signed profile + decrypted private keys. */
  Mesh.restore = function () {
    if (!pair) return;
    var out = { ev: 'restore', profile: null, priv: {} };
    user.get('profile').once(function (d) {
      if (d && typeof d === 'object') {
        out.profile = {
          abs_id: str(d.abs_id, 40), username: str(d.username, 60), avatar_url: str(d.avatar_url, 500),
          aura_points: num(d.aura_points), xp: num(d.xp), badge: str(d.badge, 30)
        };
      }
    }, { wait: 3000 });
    ['magin_memory', 'conversations', 'aura'].forEach(function (k) {
      user.get('private').get(k).once(function (e) {
        if (typeof e !== 'string') return;
        SEA.decrypt(e, pair).then(function (v) { if (v != null) out.priv[k] = v; });
      }, { wait: 3000 });
    });
    setTimeout(function () { emit(out); }, 4200);
  };

  Mesh.profilePut = function (a) {
    if (!pair) return;
    var p = a.profile || {};
    var clean = {
      abs_id: str(p.abs_id, 40) || '', username: str(p.username, 60) || '', avatar_url: str(p.avatar_url, 500) || '',
      aura_points: num(p.aura_points), xp: num(p.xp), badge: str(p.badge, 30) || '', updated: Date.now()
    };
    user.get('profile').put(clean);
    if (clean.abs_id) {
      gun.get(USERS).get(clean.abs_id).put({ pub: pair.pub, epub: pair.epub, username: clean.username, xp: clean.xp, aura: clean.aura_points, ts: Date.now() });
    }
    if (a.acct) {
      gun.get(ACCTS).get(a.acct).put({ pub: pair.pub, abs: clean.abs_id, xp: clean.xp, aura: clean.aura_points, ts: Date.now() });
    }
  };

  Mesh.privPut = function (a) {
    if (!pair || !a.key) return;
    return SEA.encrypt(a.value, pair).then(function (e) { user.get('private').get(a.key).put(e); });
  };

  // ------------------------------------------------------------------ vault + MAGIN-X DM (encrypted, account-bound)

  Mesh.vaultPut = function (a) {
    if (!pair || !a.id) return;
    return SEA.encrypt(a.item, pair).then(function (e) { user.get('vault').get(a.id).put(e); });
  };
  Mesh.vaultDel = function (a) { if (pair && a.id) user.get('vault').get(a.id).put(null); };

  Mesh.maginPut = function (a) {
    if (!pair || !a.m || !a.m.id) return;
    return SEA.encrypt(a.m, pair).then(function (e) { user.get('magin_dm').get(a.m.id).put(e); });
  };
  Mesh.maginClear = function () {
    if (!pair) return;
    user.get('magin_dm').map().once(function (e, id) { user.get('magin_dm').get(id).put(null); });
  };

  // ------------------------------------------------------------------ rooms + DMs

  function weakKey(room) {
    if (weakKeys[room]) return Promise.resolve(weakKeys[room]);
    return SEA.work(room, 'absolution-dm-v1').then(function (k) { weakKeys[room] = k; return k; });
  }

  function lookupEpub(abs) {
    var c = epubCache[abs];
    if (c && (c.epub || Date.now() - c.at < 60000)) return Promise.resolve(c.epub);
    return new Promise(function (resolve) {
      var done = false;
      gun.get(USERS).get(abs).once(function (d) {
        if (done) return; done = true;
        var e = d && typeof d.epub === 'string' ? d.epub : null;
        epubCache[abs] = { epub: e, at: Date.now() };
        resolve(e);
      }, { wait: 1500 });
      setTimeout(function () { if (!done) { done = true; epubCache[abs] = { epub: null, at: Date.now() }; resolve(null); } }, 2500);
    });
  }

  function decryptPayload(room, node) {
    var keyP;
    if (node.k === 'ecdh') {
      if (!pair) return Promise.resolve(null);
      var other = node.fe === pair.epub ? node.te : node.fe;
      if (!other) return Promise.resolve(null);
      keyP = SEA.secret(other, pair);
    } else {
      keyP = weakKey(room);
    }
    return keyP.then(function (k) { return k ? SEA.decrypt(node.d, k) : null; }).catch(function () { return null; });
  }

  function handleMsg(room, id, node) {
    var s = subs[room];
    if (!s) return;
    if (node === null) { delete s.seen[id]; emit({ ev: 'del', room: room, id: id }); return; }
    if (!node || typeof node !== 'object' || s.seen[id]) return;
    if (!node.s || !node.ts) return;
    if (Date.now() - num(node.ts) > MAX_AGE_MS) { s.seen[id] = true; return; }
    var m = {
      id: str(node.id || id, 80), s: str(node.s, 40), n: str(node.n, 60) || '', ts: num(node.ts),
      b: str(node.b, 30), rid: str(node.rid, 80), v: str(node.v, 40), to: str(node.to, 40)
    };
    if (typeof node.d === 'string') {
      s.seen[id] = true;
      decryptPayload(room, node).then(function (p) {
        if (!p || typeof p !== 'object' || typeof p.t !== 'string') { delete s.seen[id]; return; }
        m.t = str(p.t, 4000); m.rn = str(p.rn, 60); m.rt = str(p.rt, 300);
        emit({ ev: 'msg', room: room, m: m });
      });
      return;
    }
    if (typeof node.t !== 'string') return;
    s.seen[id] = true;
    m.t = str(node.t, 4000); m.rn = str(node.rn, 60); m.rt = str(node.rt, 300);
    emit({ ev: 'msg', room: room, m: m });
  }

  /** gun.get('absolution_rooms').get(roomId).map().on(...) */
  Mesh.sub = function (a) {
    var room = a.room;
    if (!room || subs[room] || !gun) return;
    var s = { seen: {} };
    subs[room] = s;
    s.msgs = gun.get(ROOMS).get(room).map();
    s.msgs.on(function (node, id) { handleMsg(room, id, node); });
    s.reacts = gun.get(REACTS).get(room).map();
    s.reacts.on(function (v, k) {
      if (v !== null && typeof v !== 'string') return;
      var i = String(k).lastIndexOf('|');
      if (i < 1) return;
      var parts = (v || '').split('\u0001');
      emit({ ev: 'react', room: room, mid: k.slice(0, i), abs: k.slice(i + 1), e: str(parts[0], 16) || '', n: str(parts[1], 60) || '' });
    });
  };

  Mesh.unsub = function (a) {
    var s = subs[a.room];
    if (!s) return;
    try { s.msgs.off(); } catch (e) { /* ignore */ }
    try { s.reacts.off(); } catch (e) { /* ignore */ }
    delete subs[a.room];
  };

  Mesh.send = function (a) {
    var room = a.room, m = a.m || {};
    if (!room || !m.id || !m.s || !gun) return;
    var node = { id: str(m.id, 80), s: str(m.s, 40), n: str(m.n, 60) || '', ts: num(m.ts) || Date.now() };
    if (m.b) node.b = str(m.b, 30);
    if (m.rid) node.rid = str(m.rid, 80);
    if (m.v) node.v = str(m.v, 40);
    var put = function () {
      gun.get(ROOMS).get(room).get(node.id).put(node, function (ack) { if (ack && ack.err) log('put ' + ack.err); });
    };
    if (!a.dm) {
      node.t = str(m.t, 4000) || '';
      if (m.rn) node.rn = str(m.rn, 60);
      if (m.rt) node.rt = str(m.rt, 300);
      put();
      return;
    }
    node.to = str(a.dm.peer, 40);
    var payload = { t: str(m.t, 4000) || '', rn: str(m.rn, 60), rt: str(m.rt, 300) };
    var peerP = pair ? lookupEpub(a.dm.peer) : Promise.resolve(null);
    return peerP.then(function (peerEpub) {
      if (peerEpub && pair) {
        return SEA.secret(peerEpub, pair).then(function (sec) {
          node.k = 'ecdh'; node.fe = pair.epub; node.te = peerEpub;
          return SEA.encrypt(payload, sec);
        });
      }
      node.k = 'w';
      return weakKey(room).then(function (k) { return SEA.encrypt(payload, k); });
    }).then(function (d) { node.d = d; put(); }).catch(log);
  };

  Mesh.react = function (a) {
    if (!a.room || !a.mid || !a.abs || !gun) return;
    gun.get(REACTS).get(a.room).get(a.mid + '|' + a.abs).put(a.e ? str(a.e, 16) + '\u0001' + (str(a.n, 60) || '') : '');
  };

  Mesh.del = function (a) { if (a.room && a.id && gun) gun.get(ROOMS).get(a.room).get(a.id).put(null); };

  // ------------------------------------------------------------------ Discover XP bars

  Mesh.levels = function (a) {
    var out = {};
    var list = (a.hashes || []).slice(0, 200);
    list.forEach(function (h) {
      gun.get(ACCTS).get(h).once(function (d) {
        if (d && typeof d === 'object') out[h] = { xp: num(d.xp), aura: num(d.aura) };
      }, { wait: 1500 });
    });
    setTimeout(function () { emit({ ev: 'levels', req: a.req, map: out }); }, list.length ? 2200 : 0);
  };

  // ------------------------------------------------------------------ bridge

  Mesh.cmd = function (s) {
    var o;
    try { o = typeof s === 'string' ? JSON.parse(s) : s; } catch (e) { return log('bad cmd'); }
    var f = o && Mesh[o.op];
    if (typeof f !== 'function' || o.op === 'cmd') return;
    try {
      Promise.resolve(f(o.a || {})).catch(function (e) { log(o.op + ': ' + (e && e.message || e)); });
    } catch (e) { log(o.op + ': ' + (e && e.message || e)); }
  };

  G.Mesh = Mesh;
  emit({ ev: 'loaded' });
})();
