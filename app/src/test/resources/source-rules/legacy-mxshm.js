var pageUrl = String(baseUrl || '').replace(/,\s*\{[\s\S]*$/, '');
var doc = org.jsoup.Jsoup.parse(String(result || ''), pageUrl);
var images = doc.select('#cp_img img, .comicpage img');
var urls = [];
var headers = JSON.parse(String(source.header || '{}'));
headers.Referer = pageUrl;
headers.Accept = 'image/webp,image/apng,image/*,*/*;q=0.8';
var options = JSON.stringify({headers: headers});
for (var i = 0; i < images.size(); i++) {
    var image = images.get(i);
    var attrs = ['data-original', 'data-src', 'data-fallback', 'src'];
    var url = '';
    for (var j = 0; j < attrs.length && !url; j++) {
        var value = String(image.attr(attrs[j])).trim();
        if (!value || /^(?:data|blob|javascript):/i.test(value)) continue;
        if (/(?:\/static\/images\/|(?:loading|placeholder|blank|spacer|onerro)\.(?:gif|png|jpe?g|webp)(?:[?#]|$))/i.test(value)) continue;
        try {
            var candidate = String(new Packages.java.net.URL(new Packages.java.net.URL(pageUrl), value));
            if (/^https?:\/\//i.test(candidate)) url = candidate;
        } catch (e) {}
    }
    if (url && urls.indexOf(url) < 0) urls.push(url);
}
if (!urls.length) throw new Error('未提取到漫画正文图片，请刷新目录或检查站点返回内容');
urls.map(function(url) {
    return '<img src="' + url.replace(/"/g, '%22') + ',' + options + '">';
}).join(String.fromCharCode(10));
