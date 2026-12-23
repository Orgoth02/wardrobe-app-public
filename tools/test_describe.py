"""Run by the build: downloads the model in a real browser and describes a drawn shirt."""
import functools, http.server, threading, time
from PIL import Image, ImageDraw
from playwright.sync_api import sync_playwright

assets = "app/src/main/assets"
im = Image.new("RGB", (768, 768), "white"); d = ImageDraw.Draw(im)
d.polygon([(250,160),(330,135),(440,135),(520,160),(640,290),(560,370),(510,320),(510,650),(260,650),(260,320),(210,370),(130,290)], fill=(232,230,224), outline=(120,120,120))
d.ellipse((290,230,390,330), fill=(200,30,40))
d.text((430,260), "POLO", fill=(10,10,10))
im.save("build/shirt.png")

class Quiet(http.server.SimpleHTTPRequestHandler):
    extensions_map = {**http.server.SimpleHTTPRequestHandler.extensions_map, ".mjs": "text/javascript", ".js": "text/javascript", ".wasm": "application/wasm"}
    def log_message(self, *a): pass

server = http.server.ThreadingHTTPServer(("127.0.0.1", 8765), functools.partial(Quiet, directory="."))
threading.Thread(target=server.serve_forever, daemon=True).start()

with sync_playwright() as p:
    context = p.chromium.launch().new_context()
    context.route("https://**", lambda route: route.abort())  # prove it works with what is in the app
    page = context.new_page()
    page.goto(f"http://127.0.0.1:8765/README.md")
    start = time.time()
    result = page.evaluate("""async () => {
      const w = new Worker('/app/src/main/assets/describe.js', {type: 'module'});
      const blob = await (await fetch('/build/shirt.png')).blob();
      return await new Promise((ok, no) => {
        w.onerror = e => no(new Error('worker: ' + e.message));
        w.onmessage = ({data}) => {
          if (data.type === 'failed') no(new Error(data.error));
          else ok({text: data.text});
        };
        w.postMessage({type: 'describe', id: 1, blob});
      });
    }""")
    print("DESCRIPTION:", result["text"])
    print("SECONDS:", round(time.time() - start))
    assert len(result["text"]) > 20
server.shutdown()
