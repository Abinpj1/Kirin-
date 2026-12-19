/* Reikai · Nuvio scraper runtime.
 * QuickJS ships the language only, so this file adds what Nuvio scrapers expect from a React Native / Node-ish host:
 * console, timers, fetch (OkHttp-backed through __http), Headers, Response, URL, URLSearchParams, TextEncoder/Decoder,
 * atob/btoa, Buffer (basic), AbortController, crypto.getRandomValues and the CommonJS module object.
 * Native bridges provided by Reikai: __log(text), __sleep(ms) and __http(method, url, headersJson, body, bodyIsB64, timeoutMs, redirect).
 */
(function (g) {
  'use strict';

  g.global = g;
  g.window = g;
  g.self = g;
  g.module = { exports: {} };
  g.exports = g.module.exports;
  g.require = function (name) { throw new Error('require("' + name + '") is not available in KIRIN'); };
  g.process = g.process || {
    env: {}, version: 'v18.0.0', versions: {}, platform: 'android',
    nextTick: function (fn) { var a = Array.prototype.slice.call(arguments, 1); Promise.resolve().then(function () { fn.apply(null, a); }); }
  };

  // ───── console ─────
  function fmt(a) {
    try {
      if (typeof a === 'string') return a;
      if (a instanceof Error) return a.stack || a.message;
      if (a === undefined) return 'undefined';
      return JSON.stringify(a);
    } catch (e) { return String(a); }
  }
  function logger() { return function () { __log(Array.prototype.map.call(arguments, fmt).join(' ')); }; }
  g.console = { log: logger(), info: logger(), warn: logger(), error: logger(), debug: logger(), trace: logger() };

  // ───── timers ─────
  var timerId = 0;
  var cancelled = {};
  g.setTimeout = function (fn, ms) {
    var id = ++timerId;
    var args = Array.prototype.slice.call(arguments, 2);
    __sleep(ms > 0 ? ms : 0).then(function () { if (!cancelled[id]) fn.apply(null, args); });
    return id;
  };
  g.clearTimeout = function (id) { cancelled[id] = true; };
  g.setInterval = function (fn, ms) {
    var id = ++timerId;
    var args = Array.prototype.slice.call(arguments, 2);
    (function tick() {
      __sleep(ms > 0 ? ms : 1).then(function () {
        if (cancelled[id]) return;
        fn.apply(null, args);
        tick();
      });
    })();
    return id;
  };
  g.clearInterval = g.clearTimeout;
  g.setImmediate = function (fn) { return g.setTimeout(fn, 0); };
  g.queueMicrotask = g.queueMicrotask || function (fn) { Promise.resolve().then(fn); };
  g.performance = g.performance || { now: function () { return Date.now(); } };

  // ───── bytes, base64, UTF-8 ─────
  var B64 = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';
  function bytesToB64(bytes) {
    var out = '';
    for (var i = 0; i < bytes.length; i += 3) {
      var a = bytes[i], b = i + 1 < bytes.length ? bytes[i + 1] : 0, c = i + 2 < bytes.length ? bytes[i + 2] : 0;
      out += B64.charAt(a >> 2) + B64.charAt(((a & 3) << 4) | (b >> 4));
      out += i + 1 < bytes.length ? B64.charAt(((b & 15) << 2) | (c >> 6)) : '=';
      out += i + 2 < bytes.length ? B64.charAt(c & 63) : '=';
    }
    return out;
  }
  function b64ToBytes(str) {
    str = String(str).replace(/[^A-Za-z0-9+\/\-_]/g, '').replace(/-/g, '+').replace(/_/g, '/');
    var out = [];
    for (var i = 0; i < str.length; i += 4) {
      var e1 = B64.indexOf(str.charAt(i)), e2 = B64.indexOf(str.charAt(i + 1));
      var e3 = i + 2 < str.length ? B64.indexOf(str.charAt(i + 2)) : -1;
      var e4 = i + 3 < str.length ? B64.indexOf(str.charAt(i + 3)) : -1;
      out.push((e1 << 2) | (e2 >> 4));
      if (e3 >= 0) out.push(((e2 & 15) << 4) | (e3 >> 2));
      if (e4 >= 0) out.push(((e3 & 3) << 6) | e4);
    }
    return new Uint8Array(out);
  }
  function utf8Encode(str) {
    var out = [];
    str = String(str);
    for (var i = 0; i < str.length; i++) {
      var c = str.charCodeAt(i);
      if (c >= 0xd800 && c <= 0xdbff && i + 1 < str.length) {
        var d = str.charCodeAt(i + 1);
        if (d >= 0xdc00 && d <= 0xdfff) { c = 0x10000 + ((c - 0xd800) << 10) + (d - 0xdc00); i++; }
      }
      if (c < 0x80) out.push(c);
      else if (c < 0x800) out.push(0xc0 | (c >> 6), 0x80 | (c & 63));
      else if (c < 0x10000) out.push(0xe0 | (c >> 12), 0x80 | ((c >> 6) & 63), 0x80 | (c & 63));
      else out.push(0xf0 | (c >> 18), 0x80 | ((c >> 12) & 63), 0x80 | ((c >> 6) & 63), 0x80 | (c & 63));
    }
    return new Uint8Array(out);
  }
  function utf8Decode(bytes) {
    var out = '';
    var i = 0;
    while (i < bytes.length) {
      var c = bytes[i++];
      if (c < 0x80) out += String.fromCharCode(c);
      else if (c >= 0xc0 && c < 0xe0) out += String.fromCharCode(((c & 31) << 6) | (bytes[i++] & 63));
      else if (c >= 0xe0 && c < 0xf0) { out += String.fromCharCode(((c & 15) << 12) | ((bytes[i] & 63) << 6) | (bytes[i + 1] & 63)); i += 2; }
      else if (c >= 0xf0) {
        var cp = ((c & 7) << 18) | ((bytes[i] & 63) << 12) | ((bytes[i + 1] & 63) << 6) | (bytes[i + 2] & 63);
        i += 3;
        cp -= 0x10000;
        out += String.fromCharCode(0xd800 + (cp >> 10), 0xdc00 + (cp & 1023));
      } else out += '\ufffd';
    }
    return out;
  }
  function toBytes(v) {
    if (v instanceof Uint8Array) return v;
    if (v instanceof ArrayBuffer) return new Uint8Array(v);
    if (ArrayBuffer.isView(v)) return new Uint8Array(v.buffer, v.byteOffset, v.byteLength);
    return new Uint8Array(v || []);
  }

  g.btoa = function (s) {
    s = String(s);
    var bytes = new Uint8Array(s.length);
    for (var i = 0; i < s.length; i++) bytes[i] = s.charCodeAt(i) & 255;
    return bytesToB64(bytes);
  };
  g.atob = function (s) {
    var bytes = b64ToBytes(s), out = '';
    for (var i = 0; i < bytes.length; i++) out += String.fromCharCode(bytes[i]);
    return out;
  };
  g.TextEncoder = g.TextEncoder || function TextEncoder() { this.encoding = 'utf-8'; };
  g.TextEncoder.prototype.encode = function (s) { return utf8Encode(s === undefined ? '' : s); };
  g.TextDecoder = g.TextDecoder || function TextDecoder(label) { this.encoding = label || 'utf-8'; };
  g.TextDecoder.prototype.decode = function (b) { return b === undefined ? '' : utf8Decode(toBytes(b)); };

  // Minimal Buffer: from / alloc / concat / isBuffer, toString(utf8 | base64 | hex).
  function Buf(bytes) { var u = new Uint8Array(bytes); Object.setPrototypeOf(u, Buf.prototype); return u; }
  Buf.prototype = Object.create(Uint8Array.prototype);
  Buf.prototype.toString = function (enc) {
    enc = (enc || 'utf8').toLowerCase();
    if (enc === 'base64') return bytesToB64(this);
    if (enc === 'hex') { var h = ''; for (var i = 0; i < this.length; i++) h += (this[i] < 16 ? '0' : '') + this[i].toString(16); return h; }
    if (enc === 'latin1' || enc === 'binary' || enc === 'ascii') { var s = ''; for (var j = 0; j < this.length; j++) s += String.fromCharCode(this[j]); return s; }
    return utf8Decode(this);
  };
  Buf.from = function (v, enc) {
    if (typeof v === 'string') {
      enc = (enc || 'utf8').toLowerCase();
      if (enc === 'base64' || enc === 'base64url') return Buf(b64ToBytes(v));
      if (enc === 'hex') { var b = []; for (var i = 0; i + 1 < v.length; i += 2) b.push(parseInt(v.substr(i, 2), 16)); return Buf(b); }
      if (enc === 'latin1' || enc === 'binary' || enc === 'ascii') { var l = []; for (var k = 0; k < v.length; k++) l.push(v.charCodeAt(k) & 255); return Buf(l); }
      return Buf(utf8Encode(v));
    }
    return Buf(toBytes(v));
  };
  Buf.alloc = function (n) { return Buf(new Uint8Array(n)); };
  Buf.isBuffer = function (v) { return v instanceof Buf; };
  Buf.concat = function (list) {
    var total = 0, i;
    for (i = 0; i < list.length; i++) total += list[i].length;
    var out = new Uint8Array(total), pos = 0;
    for (i = 0; i < list.length; i++) { out.set(list[i], pos); pos += list[i].length; }
    return Buf(out);
  };
  g.Buffer = g.Buffer || Buf;

  g.crypto = g.crypto || {
    getRandomValues: function (arr) { for (var i = 0; i < arr.length; i++) arr[i] = Math.floor(Math.random() * 4294967296) >>> 0; return arr; },
    randomUUID: function () {
      return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, function (c) {
        var r = (Math.random() * 16) | 0; return (c === 'x' ? r : (r & 3) | 8).toString(16);
      });
    }
  };

  // ───── URLSearchParams ─────
  function formEncode(s) {
    return encodeURIComponent(s).replace(/%20/g, '+').replace(/[!'()~]/g, function (c) { return '%' + c.charCodeAt(0).toString(16).toUpperCase(); });
  }
  function formDecode(s) {
    s = String(s).replace(/\+/g, ' ');
    try { return decodeURIComponent(s); } catch (e) { return s; }
  }
  function URLSearchParams(init) {
    this._list = [];
    this._onChange = null;
    if (init === undefined || init === null) return;
    if (typeof init === 'string') {
      if (init.charAt(0) === '?') init = init.slice(1);
      var parts = init.split('&');
      for (var i = 0; i < parts.length; i++) {
        if (!parts[i]) continue;
        var eq = parts[i].indexOf('=');
        var k = eq < 0 ? parts[i] : parts[i].slice(0, eq);
        var v = eq < 0 ? '' : parts[i].slice(eq + 1);
        this._list.push([formDecode(k), formDecode(v)]);
      }
    } else if (init instanceof URLSearchParams) {
      this._list = init._list.map(function (p) { return [p[0], p[1]]; });
    } else if (typeof init[Symbol.iterator] === 'function') {
      for (var pair of init) this._list.push([String(pair[0]), String(pair[1])]);
    } else {
      var keys = Object.keys(init);
      for (var j = 0; j < keys.length; j++) this._list.push([keys[j], String(init[keys[j]])]);
    }
  }
  URLSearchParams.prototype._changed = function () { if (this._onChange) this._onChange(this.toString()); };
  URLSearchParams.prototype.append = function (k, v) { this._list.push([String(k), String(v)]); this._changed(); };
  URLSearchParams.prototype.delete = function (k) { k = String(k); this._list = this._list.filter(function (p) { return p[0] !== k; }); this._changed(); };
  URLSearchParams.prototype.get = function (k) { k = String(k); for (var i = 0; i < this._list.length; i++) if (this._list[i][0] === k) return this._list[i][1]; return null; };
  URLSearchParams.prototype.getAll = function (k) { k = String(k); return this._list.filter(function (p) { return p[0] === k; }).map(function (p) { return p[1]; }); };
  URLSearchParams.prototype.has = function (k) { return this.get(k) !== null; };
  URLSearchParams.prototype.set = function (k, v) {
    k = String(k); v = String(v);
    var found = false, out = [];
    for (var i = 0; i < this._list.length; i++) {
      if (this._list[i][0] === k) { if (!found) { out.push([k, v]); found = true; } } else out.push(this._list[i]);
    }
    if (!found) out.push([k, v]);
    this._list = out;
    this._changed();
  };
  URLSearchParams.prototype.sort = function () { this._list.sort(function (a, b) { return a[0] < b[0] ? -1 : a[0] > b[0] ? 1 : 0; }); this._changed(); };
  URLSearchParams.prototype.forEach = function (fn, thisArg) { for (var i = 0; i < this._list.length; i++) fn.call(thisArg, this._list[i][1], this._list[i][0], this); };
  URLSearchParams.prototype.keys = function () { return this._list.map(function (p) { return p[0]; })[Symbol.iterator](); };
  URLSearchParams.prototype.values = function () { return this._list.map(function (p) { return p[1]; })[Symbol.iterator](); };
  URLSearchParams.prototype.entries = function () { return this._list.map(function (p) { return [p[0], p[1]]; })[Symbol.iterator](); };
  URLSearchParams.prototype[Symbol.iterator] = URLSearchParams.prototype.entries;
  URLSearchParams.prototype.toString = function () { return this._list.map(function (p) { return formEncode(p[0]) + '=' + formEncode(p[1]); }).join('&'); };
  Object.defineProperty(URLSearchParams.prototype, 'size', { get: function () { return this._list.length; } });
  g.URLSearchParams = g.URLSearchParams || URLSearchParams;
  var USP = g.URLSearchParams;

  // ───── URL ─────
  var DEFAULT_PORTS = { 'http:': '80', 'https:': '443', 'ftp:': '21', 'ws:': '80', 'wss:': '443' };
  function normalizePath(path) {
    var segs = path.split('/'), out = [];
    for (var i = 0; i < segs.length; i++) {
      var s = segs[i];
      if (s === '..') { if (out.length > 1) out.pop(); if (i === segs.length - 1) out.push(''); }
      else if (s === '.') { if (i === segs.length - 1) out.push(''); }
      else out.push(s);
    }
    return out.join('/');
  }
  var URL_RE = /^([a-zA-Z][a-zA-Z0-9+.\-]*:)?(\/\/([^\/?#]*))?([^?#]*)(\?[^#]*)?(#.*)?$/;
  function parseURL(href, base) {
    href = String(href).trim();
    var m = URL_RE.exec(href);
    if (!m) throw new TypeError('Invalid URL: ' + href);
    var protocol = m[1], authority = m[3], path = m[4] || '', search = m[5] || '', hash = m[6] || '';
    if (!protocol) {
      if (!base) throw new TypeError('Invalid URL: ' + href);
      var b = base instanceof URL ? base : new URL(String(base));
      protocol = b.protocol;
      if (authority === undefined) {
        authority = b._authority;
        if (path === '') { path = b.pathname; if (!m[5]) search = b.search; }
        else if (path.charAt(0) !== '/') path = b.pathname.replace(/[^\/]*$/, '') + path;
      }
    }
    if (authority === undefined) authority = '';
    var userinfo = '', host = authority, at = authority.lastIndexOf('@');
    if (at >= 0) { userinfo = authority.slice(0, at); host = authority.slice(at + 1); }
    var port = '', hostname = host;
    var pm = /^(.*):(\d*)$/.exec(host);
    if (pm && host.indexOf(']') < host.indexOf(':')) { hostname = pm[1]; port = pm[2]; }
    else if (pm && host.charAt(0) !== '[') { hostname = pm[1]; port = pm[2]; }
    if (port === DEFAULT_PORTS[protocol.toLowerCase()]) port = '';
    var special = DEFAULT_PORTS[protocol.toLowerCase()] !== undefined;
    if (special && path === '') path = '/';
    if (path.charAt(0) === '/') path = normalizePath(path);
    return { protocol: protocol.toLowerCase(), userinfo: userinfo, hostname: hostname.toLowerCase(), port: port, pathname: path, search: search === '?' ? '' : search, hash: hash === '#' ? '' : hash, hasAuthority: m[2] !== undefined || !!authority };
  }
  function URL(href, base) {
    var p = parseURL(href, base);
    this._p = p;
    this._sp = new USP(p.search);
    var self = this;
    this._sp._onChange = function (s) { self._p.search = s ? '?' + s : ''; };
  }
  Object.defineProperties(URL.prototype, {
    _authority: { get: function () { var p = this._p; return (p.userinfo ? p.userinfo + '@' : '') + p.hostname + (p.port ? ':' + p.port : ''); } },
    protocol: { get: function () { return this._p.protocol; }, set: function (v) { this._p.protocol = String(v).replace(/:?$/, ':'); } },
    username: { get: function () { return this._p.userinfo.split(':')[0]; } },
    password: { get: function () { return this._p.userinfo.split(':').slice(1).join(':'); } },
    hostname: { get: function () { return this._p.hostname; }, set: function (v) { this._p.hostname = String(v); } },
    port: { get: function () { return this._p.port; }, set: function (v) { this._p.port = String(v); } },
    host: { get: function () { return this._p.hostname + (this._p.port ? ':' + this._p.port : ''); } },
    origin: { get: function () { var p = this._p; return DEFAULT_PORTS[p.protocol] !== undefined ? p.protocol + '//' + this.host : 'null'; } },
    pathname: { get: function () { return this._p.pathname; }, set: function (v) { v = String(v); this._p.pathname = v.charAt(0) === '/' ? v : '/' + v; } },
    search: {
      get: function () { return this._p.search; },
      set: function (v) { v = String(v); this._p.search = v && v !== '?' ? (v.charAt(0) === '?' ? v : '?' + v) : ''; this._sp._list = new USP(this._p.search)._list; }
    },
    hash: { get: function () { return this._p.hash; }, set: function (v) { v = String(v); this._p.hash = v && v !== '#' ? (v.charAt(0) === '#' ? v : '#' + v) : ''; } },
    searchParams: { get: function () { return this._sp; } },
    href: {
      get: function () {
        var p = this._p;
        return p.protocol + (p.hasAuthority ? '//' + this._authority : '') + p.pathname + p.search + p.hash;
      }
    }
  });
  URL.prototype.toString = function () { return this.href; };
  URL.prototype.toJSON = function () { return this.href; };
  URL.canParse = function (u, b) { try { new URL(u, b); return true; } catch (e) { return false; } };
  g.URL = g.URL || URL;

  // ───── Headers ─────
  function Headers(init) {
    this._map = {};
    if (!init) return;
    var self = this;
    if (init instanceof Headers) init.forEach(function (v, k) { self.append(k, v); });
    else if (typeof init[Symbol.iterator] === 'function') { for (var p of init) this.append(p[0], p[1]); }
    else Object.keys(init).forEach(function (k) { self.append(k, init[k]); });
  }
  Headers.prototype.append = function (k, v) {
    var key = String(k).toLowerCase();
    this._map[key] = this._map[key] !== undefined ? this._map[key] + ', ' + String(v) : String(v);
  };
  Headers.prototype.set = function (k, v) { this._map[String(k).toLowerCase()] = String(v); };
  Headers.prototype.get = function (k) { var v = this._map[String(k).toLowerCase()]; return v === undefined ? null : v; };
  Headers.prototype.has = function (k) { return this._map[String(k).toLowerCase()] !== undefined; };
  Headers.prototype.delete = function (k) { delete this._map[String(k).toLowerCase()]; };
  Headers.prototype.forEach = function (fn, thisArg) { var m = this._map; var self = this; Object.keys(m).forEach(function (k) { fn.call(thisArg, m[k], k, self); }); };
  Headers.prototype.entries = function () { var m = this._map; return Object.keys(m).map(function (k) { return [k, m[k]]; })[Symbol.iterator](); };
  Headers.prototype.keys = function () { return Object.keys(this._map)[Symbol.iterator](); };
  Headers.prototype.values = function () { var m = this._map; return Object.keys(m).map(function (k) { return m[k]; })[Symbol.iterator](); };
  Headers.prototype[Symbol.iterator] = Headers.prototype.entries;
  Headers.prototype.getSetCookie = function () { var v = this.get('set-cookie'); return v ? [v] : []; };
  g.Headers = g.Headers || Headers;
  var H = g.Headers;

  // ───── Response / fetch ─────
  function Response(body, init) {
    init = init || {};
    this._text = typeof body === 'string' ? body : (body === undefined || body === null ? '' : null);
    this._bytesInit = this._text === null ? toBytes(body) : null;
    this._b64 = init._b64 || null;
    this.status = init.status === undefined ? 200 : init.status;
    this.statusText = init.statusText || '';
    this.ok = this.status >= 200 && this.status < 300;
    this.headers = init.headers instanceof H ? init.headers : new H(init.headers);
    this.url = init.url || '';
    this.redirected = false;
    this.type = 'basic';
    this.bodyUsed = false;
  }
  Response.prototype._bytes = function () {
    if (this._b64 !== null) return b64ToBytes(this._b64);
    if (this._bytesInit) return this._bytesInit;
    return utf8Encode(this._text);
  };
  Response.prototype._str = function () {
    if (this._text !== null) return this._text;
    return utf8Decode(this._b64 !== null ? b64ToBytes(this._b64) : this._bytesInit);
  };
  Response.prototype.text = function () { this.bodyUsed = true; return Promise.resolve(this._str()); };
  Response.prototype.json = function () { var self = this; return this.text().then(function (t) { return JSON.parse(t); }); };
  Response.prototype.arrayBuffer = function () { this.bodyUsed = true; var b = this._bytes(); return Promise.resolve(b.buffer.slice(b.byteOffset, b.byteOffset + b.byteLength)); };
  Response.prototype.bytes = function () { this.bodyUsed = true; return Promise.resolve(new Uint8Array(this._bytes())); };
  Response.prototype.clone = function () {
    var r = new Response(this._text === null ? this._bytesInit : this._text, { status: this.status, statusText: this.statusText, headers: this.headers, url: this.url, _b64: this._b64 });
    return r;
  };
  g.Response = g.Response || Response;

  function AbortSignal() { this.aborted = false; this.reason = undefined; this._l = []; }
  AbortSignal.prototype.addEventListener = function (t, fn) { if (t === 'abort') this._l.push(fn); };
  AbortSignal.prototype.removeEventListener = function (t, fn) { this._l = this._l.filter(function (f) { return f !== fn; }); };
  AbortSignal.prototype.throwIfAborted = function () { if (this.aborted) throw this.reason; };
  AbortSignal.timeout = function (ms) { var s = new AbortSignal(); g.setTimeout(function () { s.aborted = true; s.reason = new Error('TimeoutError'); s._l.forEach(function (f) { f({ type: 'abort' }); }); }, ms); return s; };
  function AbortController() { this.signal = new AbortSignal(); }
  AbortController.prototype.abort = function (reason) {
    var s = this.signal;
    if (s.aborted) return;
    s.aborted = true;
    s.reason = reason || new Error('AbortError');
    s._l.forEach(function (f) { f({ type: 'abort' }); });
  };
  g.AbortSignal = g.AbortSignal || AbortSignal;
  g.AbortController = g.AbortController || AbortController;

  g.fetch = function (input, init) {
    init = init || {};
    var req = (input && typeof input === 'object' && !(input instanceof URL)) ? input : null;
    var url = req && req.url ? req.url : String(input);
    var method = String(init.method || (req && req.method) || 'GET').toUpperCase();
    var headers = new H(init.headers || (req && req.headers));
    var body = init.body !== undefined ? init.body : (req && req.body !== undefined ? req.body : null);
    var isB64 = '0';
    if (init.signal && init.signal.aborted) return Promise.reject(init.signal.reason || new Error('AbortError'));
    if (body !== null && body !== undefined) {
      if (body instanceof USP) {
        if (!headers.has('content-type')) headers.set('content-type', 'application/x-www-form-urlencoded;charset=UTF-8');
        body = body.toString();
      } else if (body instanceof ArrayBuffer || ArrayBuffer.isView(body)) {
        body = bytesToB64(toBytes(body));
        isB64 = '1';
      } else {
        body = String(body);
      }
    } else body = null;
    var hobj = {};
    headers.forEach(function (v, k) { hobj[k] = v; });
    var timeout = init.timeout || 20000;
    return __http(method, url, JSON.stringify(hobj), body, isB64, timeout, init.redirect === 'manual' ? 'manual' : 'follow').then(function (raw) {
      var o = JSON.parse(raw);
      if (o.error) throw new TypeError('Network request failed: ' + o.error);
      var res = new Response(o.text !== undefined ? o.text : null, { status: o.status, statusText: o.statusText, headers: o.headers, url: o.url, _b64: o.b64 !== undefined ? o.b64 : null });
      if (o.b64 !== undefined) res._text = null;
      res.redirected = !!o.url && o.url !== url;
      return res;
    });
  };

  // ───── runner ─────
  g.__reikaiRun = async function (tmdbId, mediaType, season, episode) {
    var fn = null;
    if (g.module && g.module.exports && typeof g.module.exports.getStreams === 'function') fn = g.module.exports.getStreams;
    else if (typeof g.getStreams === 'function') fn = g.getStreams;
    else if (g.module && typeof g.module.exports === 'function') fn = g.module.exports;
    if (!fn) throw new Error('This scraper has no getStreams function');
    var res = await fn(tmdbId, mediaType, season, episode);
    if (res && !Array.isArray(res) && Array.isArray(res.streams)) res = res.streams;
    return JSON.stringify(Array.isArray(res) ? res : []);
  };
})(globalThis);
