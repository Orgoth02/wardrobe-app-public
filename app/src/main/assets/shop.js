// Run on the image search results page: returns the addresses of the photos showing there.
(() => {
  const all = [...document.images].map(i => i.src || i.dataset.src || "")
    .filter(s => /^https:\/\/(th|tse\d\.mm)\.bing\.(com|net)\/th(\/id\/|\?id=)(OIP|OPHS)/.test(s) && !/[?&]w=\d\d?(&|$)/.test(s));
  // Ordinary results first, then product listings.
  return [...new Set(all)].sort((a, b) => /OIP/.test(b) - /OIP/.test(a)).slice(0, 8);
})()
