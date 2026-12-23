"""Run by the build: fetches the CLIP model and turns the label words into numbers the app can compare photos with."""
import json, pathlib, urllib.request
import numpy as np, onnxruntime as ort
from tokenizers import Tokenizer

assets = pathlib.Path("app/src/main/assets")
base = "https://huggingface.co/Xenova/clip-vit-base-patch32/resolve/main/"
work = pathlib.Path("build/model"); work.mkdir(parents=True, exist_ok=True)

def get(name, dest):
    urllib.request.urlretrieve(base + name, dest)

get("onnx/vision_model_quantized.onnx", assets / "vision.onnx")
get("onnx/text_model_quantized.onnx", work / "text.onnx")
get("tokenizer.json", work / "tokenizer.json")

text = ort.InferenceSession(str(work / "text.onnx"))
tok = Tokenizer.from_file(str(work / "tokenizer.json"))
names = [i.name for i in text.get_inputs()]

def embed(prompt):
    ids = np.array([tok.encode(prompt).ids], dtype=np.int64)
    feed = {"input_ids": ids}
    if "attention_mask" in names: feed["attention_mask"] = np.ones_like(ids)
    v = text.run(["text_embeds"], feed)[0][0]
    return [round(float(x), 5) for x in v / np.linalg.norm(v)]

labels = (assets / "labels.js").read_text().split("=", 1)[1].strip().rstrip(";")
labels = json.loads(labels)
out = {"types": {t: embed(f"a photo of a {t.lower()}, a piece of clothing or accessory") for g in labels["types"].values() for t in g},
       "details": {d: embed("a photo of plain solid color clothing" if d == "plain" else f"a photo of clothing with {d}") for d in labels["details"]},
       "materials": {m: embed(f"a photo of clothing made of {m.lower()}") for m in labels["materials"]}}
(assets / "embeddings.js").write_text("window.EMB=" + json.dumps(out) + ";")

vision = ort.InferenceSession(str(assets / "vision.onnx"))
result = vision.run(None, {"pixel_values": np.zeros((1, 3, 224, 224), dtype=np.float32)})[0]
assert result.shape == (1, len(next(iter(out["types"].values())))), result.shape
print("model ready:", len(out["types"]), "types")
