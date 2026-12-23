# My Wardrobe

Android app: photograph your clothes, save outfits, get outfit ideas. Light and dark mode.

**Get the APK:** open [Releases](../../releases/latest) on your phone, download `MyWardrobe.apk` and open it.
Android will ask you to allow installs from your browser.

Your photos and outfits stay on your phone. Recognition uses Marqo FashionSigLIP, bundled in the APK. It runs on the phone.
Fit pics are split into pieces by SegFormer B2 clothes
([mattmdjaga](https://huggingface.co/mattmdjaga/segformer_b2_clothes), ONNX conversion by
[Xenova](https://huggingface.co/Xenova/segformer_b2_clothes)), also bundled and run on the phone.

**Non-commercial use only.** The fit pic model is built on NVIDIA's SegFormer, whose
[license](app/src/main/assets/licenses/segformer-LICENSE.txt) limits it to research or evaluation.
Don't sell this app or add ads or payments while that model is in it.
Store photo search sends only the item's name or brand, color and type to DuckDuckGo. Uninstalling the app deletes them.

Builds are signed with a private key held in the `SIGNING_KEY` Actions secret. Never commit it.
Only install APKs from this repository's own Releases page.
