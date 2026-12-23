// Runs in a background worker: a small image-captioning model (Florence-2) entirely on the phone.
import { env, Florence2ForConditionalGeneration, AutoProcessor, RawImage } from './vendor/transformers.min.js';

// The model ships inside the app, so nothing is ever fetched from the internet.
env.allowRemoteModels = false;
env.allowLocalModels = true;
env.localModelPath = new URL('./models/', import.meta.url).pathname;
env.useBrowserCache = false;
env.backends.onnx.wasm.wasmPaths = new URL('./vendor/', import.meta.url).href;
env.backends.onnx.wasm.numThreads = 1;

const MODEL = 'onnx-community/Florence-2-base-ft';
const TASK = '<MORE_DETAILED_CAPTION>';
let loading = null;

function load() {
  loading ??= Promise.all([
    Florence2ForConditionalGeneration.from_pretrained(MODEL, {
      device: 'wasm',
      dtype: { embed_tokens: 'q4', vision_encoder: 'q4', encoder_model: 'q4', decoder_model_merged: 'q4' }
    }),
    AutoProcessor.from_pretrained(MODEL)
  ]).catch(e => { loading = null; throw e; });
  return loading;
}

let queue = Promise.resolve();
onmessage = ({ data }) => {
  queue = queue.then(async () => {
    try {
      const [model, processor] = await load();
      if (data.type === 'load') return postMessage({ type: 'done', id: data.id, text: 'ready' });
      const image = await RawImage.fromBlob(data.blob);
      const inputs = await processor(image, processor.construct_prompts(TASK));
      const ids = await model.generate({ ...inputs, max_new_tokens: 110 });
      const raw = processor.batch_decode(ids, { skip_special_tokens: false })[0];
      postMessage({ type: 'done', id: data.id, text: processor.post_process_generation(raw, TASK, image.size)[TASK] });
    } catch (e) {
      postMessage({ type: 'failed', id: data.id, error: String(e && e.message || e) });
    }
  });
};
