"""Builds the three fit pic models: a clothing detector and a cutout model (encoder + decoder).

Needs torch, torchvision, transformers, timm and onnx (see .github/workflows/apk.yml).
"""
import pathlib, tempfile, urllib.request
import numpy as np, onnx, torch
from onnx import helper, numpy_helper, version_converter
from transformers import AutoModelForObjectDetection

assets = pathlib.Path(__file__).resolve().parent.parent / "app/src/main/assets"
work = pathlib.Path(tempfile.mkdtemp())

def shrink(source, target):
    """Stores the weights as 8-bit numbers, a quarter of the size. The maths still runs at full precision."""
    model = onnx.load(source)
    if next(o.version for o in model.opset_import if o.domain in ("", "ai.onnx")) < 13:
        model = version_converter.convert_version(model, 13)
    graph = model.graph
    used_by = {}
    for node in graph.node:
        for name in node.input:
            used_by.setdefault(name, node.op_type)
    added, kept = [], []
    for tensor in graph.initializer:
        value = numpy_helper.to_array(tensor)
        if value.dtype != np.float32 or value.ndim < 2 or value.size < 4096 or tensor.name not in used_by:
            kept.append(tensor)
            continue
        axis = value.ndim - 1 if used_by[tensor.name] == "MatMul" else 0
        other = tuple(i for i in range(value.ndim) if i != axis)
        scale = np.maximum(np.abs(value).max(axis=other), 1e-12).astype(np.float32) / 127
        shape = [1] * value.ndim
        shape[axis] = -1
        small = np.clip(np.round(value / scale.reshape(shape)), -127, 127).astype(np.int8)
        name = tensor.name
        kept += [numpy_helper.from_array(small, name + "_q"), numpy_helper.from_array(scale, name + "_s"),
                 numpy_helper.from_array(np.zeros_like(scale, np.int8), name + "_z")]
        added.append(helper.make_node("DequantizeLinear", [name + "_q", name + "_s", name + "_z"], [name], axis=axis))
    nodes = added + list(graph.node)
    del graph.initializer[:], graph.node[:]
    graph.initializer.extend(kept)
    graph.node.extend(nodes)
    onnx.save(model, target)

class Detector(torch.nn.Module):
    def __init__(self):
        super().__init__()
        self.model = AutoModelForObjectDetection.from_pretrained(
            "yainage90/fashion-object-detection", revision="fb0a4ff27adfe56500ab4d36e2586436eb1d2979").eval()
        # The app relies on this order.
        assert [self.model.config.id2label[i] for i in range(7)] == ["bag", "bottom", "dress", "hat", "outer", "shoes", "top"]

    def forward(self, pixel_values):
        out = self.model(pixel_values=pixel_values)
        return out.logits, out.pred_boxes

def build():
    with torch.no_grad():
        torch.onnx.export(Detector(), torch.zeros(1, 3, 640, 640), str(work / "detect.onnx"), opset_version=17,
                          input_names=["pixel_values"], output_names=["logits", "boxes"])
    shrink(str(work / "detect.onnx"), str(assets / "detect.onnx"))
    base = "https://huggingface.co/Acly/MobileSAM/resolve/0d3b403339b4674a82493d5e97964dd78089ddc8/"
    for remote, local in [("mobile_sam_image_encoder.onnx", "mask_encoder.onnx"), ("sam_mask_decoder_single.onnx", "mask_decoder.onnx")]:
        urllib.request.urlretrieve(base + remote, work / local)
        shrink(str(work / local), str(assets / local))

if __name__ == "__main__":
    build()
