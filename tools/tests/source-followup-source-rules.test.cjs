const assert = require('node:assert/strict');
const { writeFileSync, mkdtempSync, rmSync } = require('node:fs');
const { resolve, join, dirname } = require('node:path');
const { tmpdir } = require('node:os');
const { spawnSync } = require('node:child_process');
const { test } = require('node:test');
const { JavaURL, executeRule } = require('./helpers/source-rule-runtime.cjs');

const { sources, byUrl, retired } = require('./helpers/catalog.cjs');
const p5 = byUrl('https://www.4p5mha.work');
const bird = byUrl('https://nnhm7.com');
const rouman = byUrl('https://rouman5.com');
const packages = { java: { net: { URL: JavaURL } } };
const list = nodes => ({ size: () => nodes.length, get: i => nodes[i], first: () => nodes[0] || null });
const image = attrs => ({ attr: key => new String(attrs[key] || '') });
const execute = (rule, additions = {}) => executeRule(rule, {
  result: '', baseUrl: 'https://redirected.example/chapter/42', source: p5,
  Packages: packages, ...additions,
}).value;
const imgSources = html => [...String(html).matchAll(/<img src="([^\n]+?)">/g)].map(m => m[1]);

test('P5 uses the publisher fallback before broken primary URLs without discarding static uploads', () => {
  const nodes = [
    image({'data-original': '/missing.jpg', 'data-fallback': '//cdn.example/static/upload/1.jpg?sig=a&b=2'}),
    image({'data-original': '../images/2.jpg'}),
    image({'src': '/static/upload/book/3.jpg'}),
    image({'src': 'https://pic4.zhimg.com/loading.webp'}),
    image({'src': 'data:image/gif;base64,fixture'}),
    image({'data-fallback': '//cdn.example/static/upload/1.jpg?sig=a&b=2'}),
  ];
  const urls = imgSources(execute(p5.ruleContent.content, {
    org: { jsoup: { Jsoup: { parse: () => ({select: () => list(nodes)}) } } },
  }));
  assert.equal(urls.length, 3);
  assert.ok(urls[0].startsWith('https://cdn.example/static/upload/1.jpg?sig=a&b=2,'));
  assert.ok(urls[1].startsWith('https://redirected.example/images/2.jpg,'));
  assert.ok(urls[2].startsWith('https://redirected.example/static/upload/book/3.jpg,'));
  for (const url of urls) {
    const headers = JSON.parse(url.slice(url.indexOf(',{') + 1)).headers;
    assert.equal(headers.Referer, 'https://redirected.example/chapter/42');
    assert.ok(headers['User-Agent']);
  }
  assert.throws(() => execute(p5.ruleContent.content, {
    org: { jsoup: { Jsoup: { parse: () => ({select: () => list([])}) } } },
  }), /No readable chapter images/);
});

test('bird chapter links follow redirects and standard relative URL semantics', () => {
  const rule = bird.ruleToc.chapterUrl.slice(bird.ruleToc.chapterUrl.indexOf('@js:'));
  const baseUrl = 'https://redirected.example/comic/title.html';
  for (const [result, expected] of [
    ['title/chapter-1.html', 'https://redirected.example/comic/title/chapter-1.html'],
    ['/comic/title/chapter-2.html', 'https://redirected.example/comic/title/chapter-2.html'],
    ['//cdn.example/chapter-3.html', 'https://cdn.example/chapter-3.html'],
    ['', baseUrl],
  ]) assert.equal(execute(rule, {source: bird, result, baseUrl}), expected);
});

test('rouman discovery uses explicit CSS and paginated current routes, never the age-confirmation root', () => {
  const kinds = JSON.parse(rouman.exploreUrl).filter(kind => kind.url);
  assert.equal(kinds.length, 3);
  assert.equal(kinds[0].url, 'https://rouman5.com/home');
  for (const kind of kinds.slice(1)) {
    assert.ok(kind.url.includes('page={{page}}'));
    assert.notEqual(kind.url.replace('{{page}}', '1'), kind.url.replace('{{page}}', '2'));
  }
  assert.equal(rouman.ruleExplore.bookList, '@css:a.site-comic[href]');
  assert.equal(rouman.ruleExplore.bookUrl, '@css:@href');
  assert.equal(rouman.ruleExplore.name, '@css:h3@text');
  assert.ok(rouman.enabledExplore);
});

test('test runtime rejects invalid Java URL overloads and cannot leak rule source into jsLib', () => {
  assert.throws(() => new JavaURL('https://reader.example/', '/page.jpg'), /URL context/);
  assert.throws(() => executeRule('coverHeaders();', {source: p5},
    'function coverHeaders() { return source.header; }'), /source is not defined/);
});

// Enable JVM checks with a Java executable and a classpath containing Rhino, rhino-tools and Jsoup.
const nativeOptions = {skip: !process.env.SOURCE_RULE_JAVA || !process.env.SOURCE_RULE_RHINO_CLASSPATH};
function native(rule, source, html, baseUrl = 'https://redirected.example/chapter/42', extras = '') {
  const directory = mkdtempSync(join(tmpdir(), 'wanjuan-source-rhino-'));
  const path = join(directory, 'fixture.js');
  const code = rule.replace(/^@js:\s*/, '').replace(/^<js>\s*/, '').replace(/\s*<\/js>$/, '');
  const bindings = 'var source=' + JSON.stringify(source) + ';var result=' + JSON.stringify(html)
    + ';var baseUrl=' + JSON.stringify(baseUrl) + ';var book={};'
    + 'var java={get:function(){return "1";},base64Decode:function(value){return String(new Packages.java.lang.String(Packages.java.util.Base64.getDecoder().decode(String(value)),"UTF-8"));}};'
    + extras;
  const script = `var cx=Packages.org.mozilla.javascript.Context.getCurrentContext();
    cx.setLanguageVersion(Packages.org.mozilla.javascript.Context.VERSION_ES6);cx.setInterpretedMode(true);
    var shared=cx.initStandardObjects();
    cx.evaluateString(shared,${JSON.stringify(source.jsLib || '')},"library",1,null);
    new Packages.org.mozilla.javascript.NativeJavaObject(this,shared,null).preventExtensions();
    var child=new Packages.org.mozilla.javascript.NativeObject();
    var wrapped=new Packages.org.mozilla.javascript.NativeJavaObject(this,child,null);
    wrapped.setPrototype(shared);wrapped.setParentScope(null);
    cx.evaluateString(child,${JSON.stringify(bindings)},"bindings",1,null);
    var value=cx.evaluateString(child,${JSON.stringify(code)},"rule",1,null);
    Packages.org.mozilla.javascript.ScriptableObject.putProperty(child,"fixtureResult",value);
    print(cx.evaluateString(child,"JSON.stringify({value:fixtureResult,book:book})","output",1,null));`;
  writeFileSync(path, script, 'utf8');
  try {
    const result = spawnSync(process.env.SOURCE_RULE_JAVA,
      ['-Dfile.encoding=UTF-8', '-Dstdout.encoding=UTF-8', '-Dstderr.encoding=UTF-8',
        '-cp', process.env.SOURCE_RULE_RHINO_CLASSPATH,
        'org.mozilla.javascript.tools.shell.Main', '-f', path], {encoding: 'utf8', timeout: 15000});
    assert.equal(result.status, 0, result.stderr || result.error?.message);
    return JSON.parse(result.stdout.trim());
  } finally {
    assert.equal(dirname(resolve(directory)), resolve(tmpdir()));
    rmSync(directory, {recursive: true, force: true});
  }
}

test('native Rhino and Jsoup: P5 fallback images and relative detail covers', nativeOptions, () => {
  const value = native(p5.ruleContent.content, p5,
    '<img class="lazy" data-original="/broken.jpg" data-fallback="/static/upload/real.jpg"><img class="lazy" src="/page2.jpg">').value;
  assert.equal(imgSources(value).length, 2);
  assert.ok(value.includes('https://redirected.example/static/upload/real.jpg,'));
  const info = JSON.parse(native(p5.ruleBookInfo.init, p5,
    '<div class="detail-main-cover"><img src="/cover.jpg"></div><p class="detail-main-info-title">Fixture</p>').value);
  assert.equal(info.cover, 'https://redirected.example/cover.jpg');
});

test('native Rhino and Jsoup: bird lazy attributes and URL context are usable', nativeOptions, () => {
  const value = native(bird.ruleContent.content, bird,
    '<div class="img-wrap"><img data-src="//cdn.example/1.jpg"></div><div class="view-imgBox"><img src="../2.jpg"></div>').value;
  assert.equal(imgSources(value).length, 2);
  assert.ok(value.includes('https://redirected.example/2.jpg,'));
});

test('native Rhino and Jsoup: sealed shared library can generate covers and body headers', nativeOptions, () => {
  const source = sources.find(s => s.bookSourceUrl === 'https://xchina001.site');
  const value = native(source.ruleContent.content, source,
    '<div class="photo-image"><div class="img" style="background-image:url(\'/1.webp?sig=a_b\')"></div></div>',
    'https://reader.example/photo/id-42.html');
  assert.equal(value.book.type, 64);
  assert.ok(value.value.includes('https://reader.example/1.webp?sig=a_b,{'));
  const cover = native(source.ruleBookInfo.coverUrl, source,
    '<meta property="og:image" content="//cdn.example/cover.jpg">').value;
  assert.ok(cover.startsWith('https://cdn.example/cover.jpg,{'));
  assert.ok(JSON.parse(source.exploreUrl).filter(entry => entry.url).length > 60);
});

function catalogCards(html) {
  const source = byUrl('https://xchina001.site');
  const { bookList, bookUrl, name, coverUrl } = source.ruleExplore;
  assert.equal(source.ruleSearch.bookList, bookList);
  assert.deepEqual([bookUrl, name, coverUrl], ['$.bookUrl', '$.name', '$.coverUrl']);
  assert.ok(bookList.endsWith('</js>\n$[*]'));
  return JSON.parse(native(bookList.split('</js>')[0], source, html, 'https://reader.example/').value);
}

test('native Jsoup: current and legacy cards exclude categories, duplicates and empty links', nativeOptions, () => {
  const cards = catalogCards(`<main>
    <a href="/videos">Category</a><a href="/photo/02"></a>
    <a href="/video/ab"><span class="truncate">《Video》</span></a>
    <a href="/video/ab">Duplicate</a>
    <a href="/photo/02"><img src="/cover.jpg" alt="Gallery"></a></main>
    <div class="item"><div class="title"><a href="/fiction/3.html">Fiction</a></div></div>`);
  assert.deepEqual(cards.map(c => [c.name, c.bookUrl]), [
    ['Video', 'https://reader.example/video/ab'], ['Gallery', 'https://reader.example/photo/02'],
    ['Fiction', 'https://reader.example/fiction/3.html'],
  ]);
  assert.ok(cards[1].coverUrl.startsWith('https://reader.example/cover.jpg,{'));
  assert.equal(JSON.parse(cards[1].coverUrl.split(/,(?=\{)/)[1]).headers.Referer, 'https://reader.example/');
});

test('native Jsoup: list errors stay distinct from a valid empty result', nativeOptions, () => {
  assert.throws(() => catalogCards('<title>Just a moment</title>'), /验证未完成/);
  assert.throws(() => catalogCards('<section>Unknown</section>'), /未识别到作品列表/);
  assert.deepEqual(catalogCards('<main></main>'), []);
});

test('native Jsoup: a repeated chapter name across volumes is preserved and a stray link is dropped', nativeOptions, () => {
  const source = byUrl('https://9ksw.com');
  const [css, code] = source.ruleToc.chapterList.split('@js:');
  const rule = `@js:result = org.jsoup.Jsoup.parse(String(result)).select(${JSON.stringify(css.slice(5))});
    ${code}\nchapters.map(function (link) { return String(link.attr('href')); });`;
  const url = i => `/novel1/chapter${i}.html`;
  const links = numbers => numbers.map(i => `<a href="${url(i)}">第一章</a>`).join('');
  const html = `<div id="new-chapter">${links([56])}</div>
    <div id="list-chapter"><div class="list-chapter">${links([60, 50, 51, 64, 52, 55, 56, 57])}</div></div>`;
  assert.deepEqual(native(rule, source, html).value, [50, 51, 52, 55, 56].map(url));
  assert.throws(() => native(rule, source, '<title>Error</title>'), /原站未返回目录/);
  const sparse = `<div id="list-chapter"><div class="list-chapter">${links([2, 5, 9])}</div></div>`;
  assert.deepEqual(native(rule, source, sparse).value, [2, 5, 9].map(url));
});

test('native Jsoup: upstream error page is not mistaken for an empty SF directory', nativeOptions, () => {
  const source = byUrl('https://mm.sfacg.com');
  const rule = source.ruleToc.chapterList.slice(1) + '\nchapters.size();';
  assert.throws(() => native(rule, source, '<div class="error_bg">Unavailable</div>'), /原站详情页/);
  assert.equal(native(rule, source, '<div class="comic_main_list"><a href="1">one</a></div>').value, 1);
});

test('native Rhino: fiction images and video headers do not need rule bindings in jsLib', nativeOptions, () => {
  const source = sources.find(s => s.bookSourceUrl === 'https://xchina001.site');
  const fiction = native(source.ruleContent.content, source,
    '<div class="fiction-body"><p><img src="/page.jpg"></p></div>', 'https://reader.example/fiction/id-42.html');
  assert.equal(fiction.book.type, 64);
  assert.ok(fiction.value.includes('https://reader.example/page.jpg,{'));
  const video = native(source.ruleContent.content, source,
    'new VideoPlayer("player", {src:"/media/master.m3u8?token=fresh"});', 'https://reader.example/video/id-42.html');
  assert.equal(video.book.type, 4);
  assert.ok(video.value.startsWith('https://reader.example/media/master.m3u8?token=fresh,{'));
});

test('native Rhino: rules use Packages rather than the rule helper for Java classes', nativeOptions, () => {
  const comic = sources.find(s => s.bookSourceUrl === 'https://xman7.org');
  assert.ok(native(comic.ruleContent.content, comic, '<center><img data-src="../page.jpg"></center>')
    .value.includes('https://redirected.example/page.jpg'));
  const wan = sources.find(s => s.bookSourceName === '万年漫画');
  assert.ok(native(wan.ruleBookInfo.coverUrl, wan, '<div class="c-img"><img data-src="/cover.jpg"></div>')
    .value.startsWith('https://redirected.example/cover.jpg,'));
  const page = '<article class="excerpt"><h2><a href="/post/42.html">Fixture</a></h2><div class="thumbnail"><img data-src="/cover.jpg"></div></article>';
  const search = native('@js:result=org.jsoup.Jsoup.parse(String(result)).select("article.excerpt").first();'
    + wan.ruleSearch.coverUrl.slice(4), wan, page).value;
  assert.ok(search.startsWith('https://redirected.example/cover.jpg,'));
  const discoveryScript = wan.ruleExplore.bookList.slice(4, wan.ruleExplore.bookList.indexOf('</js>'));
  const discovery = JSON.parse(native(discoveryScript, wan, page).value);
  assert.equal(discovery.data[0].bookUrl, 'https://redirected.example/post/42.html');
});

for (const [source, html] of [
  [retired['久久漫画'], '<div class="view-main-1 readForm"><img src="../1.jpg"></div>'],
  [byUrl('https://www.jjmhw.cc/'), '<div class="view-main-1 readForm"><img src="../1.jpg"></div>'],
  [byUrl('https://www.san449.com/'), '<div class="article-content"><img data-original="../1.jpg"></div>'],
  [byUrl('https://www.manmanapp.com#yc1101'), '<img class="man_img" src="../1.jpg">'],
]) {
  test(`native Rhino and Jsoup: ${source.bookSourceName || 'legacy jjmhw'} handles Java empty-string attributes`, nativeOptions, () => {
    assert.ok(native(source.ruleContent.content, source, html).value.includes('https://redirected.example/1.jpg,'));
  });
}

test('native Rhino: reader-provided servers, image arrays and signed text URLs use valid constructors', nativeOptions, () => {
  const hitomi = sources.find(s => s.bookSourceName === 'Hitomi');
  const content = hitomi.ruleContent.content.slice(hitomi.ruleContent.content.indexOf('@js:'));
  assert.ok(native(content, hitomi, 'data/1.jpg', undefined,
    'java.getString=function(){return "https://cdn.example/";};').value.includes('https://cdn.example/data/1.jpg,'));
  const comic = byUrl('https://7mmtv.sx');
  assert.ok(native(comic.ruleContent.content, comic,
    'Large_cgurl[1] = "https://cdn.example/1.jpg";').value.includes('https://cdn.example/1.jpg,'));
  const novel = sources.find(s => s.bookSourceUrl === 'https://aabook.xyz');
  const page = 'function ajaxGetContent(chapid){$.get("./_getcontent.php?id="+chapid+"&v=token")}ajaxGetContent("605")';
  assert.ok(native(novel.ruleContent.content, novel, page, 'https://reader.example/read-605.html',
    'java.ajax=function(url){if(String(url).indexOf("https://reader.example/_getcontent.php?id=605&v=token,")!==0)throw new Error("Wrong URL");return Array(20).join("Readable fixture paragraph. ");};')
    .value.startsWith('Readable fixture paragraph.'));
});

test('directory pagination expands only matching pages and preserves sequential fallback', () => {
  const source = byUrl('https://9ksw.com');
  const pages = (next, last) => Array.from(execute(source.ruleToc.nextTocUrl, {
    source, java: { getString: selector => selector.includes('Next') ? next : last },
  }));
  assert.deepEqual(pages('', ''), []);
  assert.deepEqual(pages('/book/?p=2', '/book/?p=4'), ['/book/?p=2', '/book/?p=3', '/book/?p=4']);
  assert.deepEqual(pages('/book/?p=2', '/other/?p=6'), ['/book/?p=2']);
  assert.deepEqual(pages('/book/?p=2', '/book/?p=999999'), ['/book/?p=2']);
  assert.deepEqual(pages('/book/?p=3', ''), ['/book/?p=3']);
});

test('native Jsoup: author discovery omits headings and biographies and resolves book links', nativeOptions, () => {
  const source = byUrl('http://m.gulongbbs.com/wuxia/');
  const kinds = source.exploreUrl.trim().split('\n').map(line => line.split('::'));
  assert.deepEqual(kinds[0], ['A', '']);
  assert.equal(kinds[1][1], 'aofeiyang/');
  assert.ok(!kinds.some(([, url]) => url === '/'));
  const css = source.ruleExplore.bookList.split('@put:')[0].slice(5);
  const html = `<table><tr><th>Author</th></tr><tr><td>Biography</td></tr>
    <tr><td><a href="book/">Book</a></td><td></td><td><a href="short/1.html">Story</a></td></tr></table>`;
  const links = native(`@js:var nodes = org.jsoup.Jsoup.parse(String(result)).select(${JSON.stringify(css)});
    var urls = []; for (var i = 0; i < nodes.size(); i++) urls.push(String(nodes.get(i).attr('href'))); urls;`,
    source, html).value;
  assert.deepEqual(links, ['book/', 'short/1.html']);
  const script = source.ruleExplore.bookUrl.split('@js:')[1];
  assert.equal(execute(script, {source, baseUrl: 'https://m.gulongbbs.com/wuxia/author/', result: links[0]}),
    'https://www.gulongbbs.com/wuxia/author/book/');
});

test('mobile directory pagination respects the advertised book, order and page limit', () => {
  const source = byUrl('http://m.b5200.net');
  const pages = (next, last) => Array.from(execute(source.ruleToc.nextTocUrl, {
    source, java: { getString: css => css.includes('下一页') ? next : last },
  }));
  assert.ok(source.ruleToc.chapterList.startsWith('-'));
  const page = n => `/wapbook-123_${n}_1/`;
  assert.deepEqual(pages('', ''), []);
  assert.deepEqual(pages(page(2), page(4)), [page(2), page(3), page(4)]);
  for (const last of ['', '/wapbook-456_4_1/', '/wapbook-123_4/', page(10000)]) {
    assert.deepEqual(pages(page(2), last), [page(2)]);
  }
  assert.deepEqual(pages(page(3), page(6)), [page(3)]);
});

test('browser readers wait for the actual chapter and do not cache validation messages', () => {
  const source = byUrl('https://book.washai.net');
  const web = elements => execute(source.ruleContent.webJs, {
    document: { querySelector: selector => elements[selector] || null },
  });
  const body = '#showReading .readChapterAppendBody';
  assert.equal(web({}), null);
  assert.equal(web({ [body]: { textContent: ' ' } }), null);
  assert.equal(web({ [body]: { textContent: 'chapter', outerHTML: '<p>chapter</p>' } }), '<p>chapter</p>');
  assert.equal(web({ '.front-guard-error': { outerHTML: '<p>error</p>' } }), '<p>error</p>');
  const parse = (message, text) => execute(source.ruleContent.content, {
    java: { getString: css => css.includes('front-guard-error') ? message : text },
  });
  assert.throws(() => parse('validation', ''), /校验未通过/);
  assert.throws(() => parse('', '本章暂无内容'), /暂未提供/);
  assert.equal(parse('', 'chapter'), 'chapter');
});

test('a collapsed directory is expanded before its links are extracted', () => {
  const source = byUrl('https://www.alicesw3.homes/');
  const url = execute(source.ruleBookInfo.tocUrl, { source });
  const options = JSON.parse(url.slice(url.indexOf(',') + 1));
  assert.equal(options.webView, true);
  let expanded = false;
  const more = { textContent: '展开全部 61 章', click: () => { expanded = true; } };
  let loaded = 10;
  const toc = {
    querySelector: () => expanded ? null : more,
    querySelectorAll: () => ({ length: loaded }),
    dataset: {}, outerHTML: '<section>complete</section>',
  };
  const document = { getElementById: id => id === 'chapters' ? toc : null };
  assert.equal(execute(options.webJs, { document }), null);
  assert.ok(expanded);
  assert.equal(execute(options.webJs, { document }), null);
  loaded = 61;
  assert.equal(execute(options.webJs, { document }), toc.outerHTML);
  assert.equal(byUrl('https://www.alicesw.com').ruleBookInfo.tocUrl, source.ruleBookInfo.tocUrl);
});

test('native Jsoup: ignore previews, include both plain and tagged chapter rows', nativeOptions, () => {
  const links = (source, html) => {
    const css = source.ruleToc.chapterList.slice(5);
    return native(`@js:var links = org.jsoup.Jsoup.parse(String(result)).select(${JSON.stringify(css)});
      var urls = []; for (var i = 0; i < links.size(); i++) urls.push(String(links.get(i).attr('href'))); urls;`,
    source, html).value;
  };
  assert.deepEqual(links(byUrl('https://www.banshanren.com'), `<ul class="chapter_list">
    <li><div><a href="1">First</a></div></li><li class="volume_chapter"><a href="2">Second</a></li>
    <li>Volume two</li></ul>`), ['1', '2']);
  assert.deepEqual(links(byUrl('https://www.biyuwu.cc/'), `<div class="cover">
    <ul class="chapter"><li><a href="99">Latest</a></li></ul>
    <ul class="chapter"><li><a href="1">First</a></li></ul></div>`), ['1']);
  assert.deepEqual(links(byUrl('https://www.30314.cn'), `<section id="catalog-chapters">
    <ol class="chapter-grid"><li><a href="1">First</a></li></ol>
    <nav class="page-pagination"><a href="next">下一页</a></nav></section>`), ['1']);
});

test('native Rhino: trailing slash and Java strings do not break the first search request', nativeOptions, () => {
  const source = byUrl('https://bcshuku.com/');
  const result = native(source.searchUrl, source, '', source.bookSourceUrl,
    `source.bookSourceUrl = new Packages.java.lang.String(source.bookSourceUrl); var key = 'a & b', page = 1;`);
  const url = new URL(result.value);
  assert.equal(url.pathname, '/e/search/index.php');
  assert.equal(url.searchParams.get('keyboard'), 'a & b');
});

test('native Jsoup: search challenges are reported separately from genuine empty lists', nativeOptions, () => {
  const forms = [
    ['https://m.paipaiwx.com', '<div class="slideBox"><div class="slider"></div></div>', '<div class="hot_sale">Book</div>'],
    ['https://www.30314.cn', '<dialog id="search-verification"></dialog>', '<table id="bookcon"><tr><td><a href="/book">Book</a></td></tr></table>'],
  ];
  for (const [url, challenge, listing] of forms) {
    const source = byUrl(url);
    const count = html => native(source.ruleSearch.bookList.replace(/;$/, '.size();'), source, html).value;
    assert.throws(() => count(challenge), /搜索需要.*验证/);
    assert.equal(count('<p>No results</p>'), 0);
    assert.equal(count(listing), 1);
  }
});
