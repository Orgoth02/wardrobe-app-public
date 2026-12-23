# My Wardrobe

Android app: photograph your clothes, save outfits, get outfit ideas. Light and dark mode.

**Get the APK:** open [Releases](../../releases/latest) on your phone, download `MyWardrobe.apk` and open it.
Android will ask you to allow installs from your browser.

Your photos and outfits stay on your phone. Recognition uses Marqo FashionSigLIP, bundled in the APK. It runs on the phone.
Fit pics are split into pieces by two more bundled models that also run on the phone:
[fashion-object-detection](https://huggingface.co/yainage90/fashion-object-detection) by yainage90 (MIT) finds each
piece, and [MobileSAM](https://github.com/ChaoningZhang/MobileSAM) (Apache 2.0, ONNX files from
[Acly](https://huggingface.co/Acly/MobileSAM)) cuts it out. The detector's author trained it partly on ModaNet,
whose labels are published for non-commercial use (CC BY-NC 4.0), so check that before selling the app.
Store photo search sends only the item's name or brand, color and type to DuckDuckGo. Uninstalling the app deletes them.

Builds are signed with a private key held in the `SIGNING_KEY` Actions secret. Never commit it.
Only install APKs from this repository's own Releases page.
