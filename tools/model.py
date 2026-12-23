"""Run by the build: fetches the CLIP model and turns the label words into numbers the app can compare photos with."""
import json, pathlib, urllib.request
import numpy as np, onnxruntime as ort
from tokenizers import Tokenizer

assets = pathlib.Path("app/src/main/assets")
# FashionSigLIP: a model trained on clothing (Apache 2.0).
base = "https://huggingface.co/Marqo/marqo-fashionSigLIP/resolve/main/"
work = pathlib.Path("build/model"); work.mkdir(parents=True, exist_ok=True)

def get(name, dest):
    urllib.request.urlretrieve(base + name, dest)

get("onnx/vision_model_q4.onnx", assets / "vision.onnx")
get("onnx/text_model_q4.onnx", work / "text.onnx")
get("tokenizer.json", work / "tokenizer.json")
# Finds each garment in a photo of a person (SegFormer B2 clothes).
urllib.request.urlretrieve("https://huggingface.co/Xenova/segformer_b2_clothes/resolve/main/onnx/model_quantized.onnx", assets / "parts.onnx")

text = ort.InferenceSession(str(work / "text.onnx"))
tok = Tokenizer.from_file(str(work / "tokenizer.json"))
names = [i.name for i in text.get_inputs()]

def embed(prompt):
    ids = np.array([(tok.encode(prompt).ids + [1] * 64)[:64]], dtype=np.int64)
    feed = {"input_ids": ids}
    if "attention_mask" in names: feed["attention_mask"] = np.ones_like(ids)
    v = text.run(["text_embeds"], feed)[0][0]
    return [round(float(x), 5) for x in v / np.linalg.norm(v)]

labels = (assets / "labels.js").read_text().split("=", 1)[1].strip().rstrip(";")
labels = json.loads(labels)
out = {"types": {t: embed(f"a photo of a {t.lower()}, a piece of clothing or accessory") for g in labels["types"].values() for t in g},
       "motifs": {m: embed("a photo of clothing with " + prompt) for m, prompt in labels["motifs"].items()},
       "materials": {m: embed(f"a photo of clothing made of {m.lower()}") for m in labels["materials"]}}
(assets / "embeddings.js").write_text("window.EMB=" + json.dumps(out) + ";")

vision = ort.InferenceSession(str(assets / "vision.onnx"))
result = vision.run(None, {"pixel_values": np.zeros((1, 3, 224, 224), dtype=np.float32)})[0]
assert result.shape == (1, len(next(iter(out["types"].values())))), result.shape
print("model ready:", len(out["types"]), "types")
