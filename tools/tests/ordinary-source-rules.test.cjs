const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { resolve } = require('node:path');
const { test } = require('node:test');
const vm = require('node:vm');

const { sources: samples, byUrl, retired } = require('./helpers/catalog.cjs');
const bundled = JSON.parse(readFileSync(resolve(__dirname, '../../app/src/main/assets/defaultData/bookSources.json'), 'utf8'));

test('removed unavailable sources are absent from both active catalogs', () => {
  const removed = new Set([
    '酷看漫画 Kukk', '望书阁', '漫画鱼', 'FQXS123小说', '酷看漫画 Kukk Haxc',
    'ManhuaUS英文', '好看漫画', 'MangaOnlineTeam英文', '消消乐听书',
  ]);
  assert.deepEqual([...samples, ...bundled].filter(source => removed.has(source.bookSourceName)), []);
  assert.deepEqual(bundled, []);
});

test('comic image rules preserve absolute URLs and resolve relative paths', () => {
  const source = retired['国漫吧'];
  const urls = ['https://cdn.example/1.jpg', 'http://cdn.example/2.jpg', '//cdn.example/3.jpg', '/Manhua/4.jpg'];
  const script = source.ruleContent.content.replace(/^@js:/, '');
  const html = vm.runInNewContext(script, {
    result: 'eval((function(){}))',
    eval: () => undefined,
    cInfo: { fs: urls },
    baseUrl: 'https://reader.example/chapter/1',
  });
  assert.ok(html.includes('https://cdn.example/1.jpg,'));
  assert.ok(html.includes('http://cdn.example/2.jpg,'));
  assert.ok(html.includes('https://cdn.example/3.jpg,'));
  assert.ok(html.includes('http://images.720rs.com/Manhua/4.jpg,'));
  assert.ok(html.includes('"Referer":"https://reader.example/chapter/1"'));
  assert.ok(!html.includes('720rs.comhttp'));
});

test('desktop comic decoder restores all nonce fragments', () => {
  const source = byUrl('https://m.ac.qq.com');
  const data = Buffer.from(JSON.stringify({ picture: [{ url: 'https://cdn.example/page.jpg' }] })).toString('base64');
  const result = "var DATA = '" + 'xyz' + data + "'; window[\"no\"+\"nce\"] = '0xyz';";
  const html = vm.runInNewContext(source.ruleContent.content.slice(4), {
    result, baseUrl: 'https://reader.example/free-chapter',
    java: { base64Decode: value => Buffer.from(value, 'base64').toString('utf8') },
  });
  assert.ok(html.includes('https://cdn.example/page.jpg,'));
  assert.throws(() => vm.runInNewContext(source.ruleContent.content.slice(4), { result: '<html>login required</html>' }));
});

test('comic CDN comes from public page configuration and paid chapters are refused', () => {
  const script = byUrl('https://m.zymk.cn/').ruleContent.content.slice(4);
  const page = `price:0,start_var:1,end_var:2,chapter_image:{high:"Book/$$.webp"},baidutmpArr:'["http://new-cdn.example/comic/Book/1.webp"]'`;
  const html = vm.runInNewContext(script, { result: page, baseUrl: 'https://reader.example/free' });
  assert.ok(html.includes('https://new-cdn.example/comic/Book/1.webp,'));
  assert.ok(html.includes('https://new-cdn.example/comic/Book/2.webp,'));
  assert.equal((html.match(/<img /g) || []).length, 2);
  assert.throws(() => vm.runInNewContext(script, { result: page.replace('price:0', 'price:1') }));
});

test('image header decoding only removes the known wrapper before a JPEG signature', () => {
  const jpeg = Buffer.from([255, 216, 255, 224, 1, 2, 3]);
  const wrapped = Buffer.concat([Buffer.alloc(80, 254), jpeg]);
  for (const name of ['新漫画（经典分类）', '新漫画（推荐分类）']) {
    const rule = samples.find(s => s.bookSourceName === name).ruleContent.imageDecode;
    for (const bytes of [jpeg, wrapped]) {
      const decoded = vm.runInNewContext(rule, {
        result: bytes,
        Packages: { java: { util: { Arrays: { copyOfRange: (b, start, end) => b.subarray(start, end) } } } },
      });
      assert.deepEqual(decoded, jpeg);
    }
  }
});

test('public image AES decoding uses the prefixed IV', () => {
  const crypto = require('node:crypto');
  const rule = byUrl('https://www.51comics.com/').ruleContent.imageDecode;
  const key = Buffer.from('NlgrYjYuRT5ic1hifSs9Tg==', 'base64');
  const iv = Buffer.alloc(16, 17);
  const clear = Buffer.from('RIFF fixture WEBP payload');
  const cipher = crypto.createCipheriv('aes-128-cbc', key, iv);
  const encrypted = Buffer.concat([iv, cipher.update(clear), cipher.final()]);
  const decoded = vm.runInNewContext(rule, {
    result: encrypted,
    Packages: { java: { util: { Arrays: { copyOfRange: (b, start, end) => b.subarray(start, end) } } } },
    java: {
      base64DecodeToByteArray: s => Buffer.from(s, 'base64'),
      createSymmetricCrypto: (mode, actualKey, actualIv) => ({ decrypt: bytes => {
        assert.equal(mode, 'AES/CBC/PKCS5Padding');
        const decipher = crypto.createDecipheriv('aes-128-cbc', actualKey, actualIv);
        return Buffer.concat([decipher.update(bytes), decipher.final()]);
      } }),
    },
  });
  assert.deepEqual(decoded, clear);
});

for (const url of ['https://yemancomic.com', 'https://m.mhkami.com', 'https://www.yydsmh.com']) {
  const source = byUrl(url);
  test(`${source.bookSourceName} loads complete public batches and reports denials`, () => {
    const rule = source.ruleContent.content.slice(4);
    for (const token of ['', 'page +/&']) {
      const calls = [];
      const start = token ? 7 : 0;
      const attrs = { 'data-aid': '2', 'data-chapter-id': '1', 'data-ctok': token, 'data-pic-index': String(start) };
      const slots = { size: () => 12, first: () => ({ attr: key => attrs[key] }) };
      const context = {
        result: '<html>fixture</html>', baseUrl: 'https://reader.example/chapter/1',
        org: { jsoup: { Jsoup: { parse: () => ({ select: selector => selector.includes('img-box')
          ? { size: () => 0 } : slots }) } } },
        java: { ajax: request => {
          const options = JSON.parse(request.slice(request.indexOf(',') + 1));
          assert.equal(options.headers.Referer, 'https://reader.example/chapter/1');
          const body = new URLSearchParams(options.body);
          assert.equal(body.get('id'), '1');
          assert.equal(body.get('aid'), '2');
          assert.equal(body.get('ctok'), token || null);
          assert.equal(body.get('js_ver'), token ? 'p1a-20261202' : null);
          const offset = Number(body.get('offset'));
          const limit = Number(body.get('limit'));
          assert.equal(limit, token ? 5 : 10);
          calls.push(offset);
          const pic = Array.from({ length: Math.min(limit, start + 12 - offset) },
            (_, i) => ({ pic: `https://cdn.example/${offset + i}.jpg` }));
          return JSON.stringify({ code: 1, data: { pic } });
        } },
      };
      const html = vm.runInNewContext(rule, context);
      assert.deepEqual(calls, token ? [7, 12, 17] : [0, 10]);
      assert.equal((html.match(/<img /g) || []).length, 12);
      assert.ok(!html.includes('ctok'));
      context.java.ajax = () => JSON.stringify({ code: 0, msg: 'Login required' });
      assert.throws(() => vm.runInNewContext(rule, context), /Login required/);
      context.java.ajax = () => JSON.stringify({ code: 1, data: { pic: [{ pic: '/only.jpg' }] } });
      assert.throws(() => vm.runInNewContext(rule, context), /未加载完整/);
    }
  });
}

test('signed chapter endpoints request fresh responses without changing authorization fields', () => {
  const url = byUrl('https://comic.mkzhan.com/').ruleToc.chapterUrl;
  const options = JSON.parse(url.slice(url.indexOf(',') + 1));
  const endpoint = 'https://reader.example/content?sign=fixture&uid=1';
  for (const now of [1000, 2000]) {
    assert.equal(vm.runInNewContext(options.js, { result: endpoint, Date: { now: () => now } }),
      endpoint + '&_=' + now);
  }
  assert.ok(!url.includes('{{Date.now()}}'));
  assert.ok(url.includes('&sign='));
  assert.ok(url.includes('&uid='));
});

test('comic search avoids HTTP redirects while preserving source identity', () => {
  const source = byUrl('https://m.iyouman.com');
  assert.ok(source.searchUrl.startsWith('https://m.kanman.com/'));
  assert.equal(new URL(source.searchUrl).searchParams.get('search_key'), '{{key}}');
});
