"""Run by the build: puts the description model inside the app so phones download nothing extra."""
from huggingface_hub import snapshot_download

snapshot_download("onnx-community/Florence-2-base-ft", local_dir="app/src/main/assets/models/onnx-community/Florence-2-base-ft",
                  allow_patterns=["*.json", "*.txt", "onnx/embed_tokens_q4.onnx", "onnx/vision_encoder_q4.onnx",
                                  "onnx/encoder_model_q4.onnx", "onnx/decoder_model_merged_q4.onnx"])
