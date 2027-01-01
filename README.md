# My Wardrobe

Android app: photograph your clothes, save outfits, keep fit pics with each piece linked, get outfit ideas and what to buy next. Light and dark mode.

**Get the APK:** open [Releases](../../releases/latest) on your phone, download `MyWardrobe.apk` and open it.
Android will ask you to allow installs from your browser.

Your photos and outfits stay on your phone. Recognition uses Marqo FashionSigLIP, bundled in the APK. It runs on the phone.
The Shop tab sends a short search such as "men's tan chinos" to Bing to show photos.
Store photo search, which opens only when you tap it, sends only the item's name or brand, color and type to DuckDuckGo. Uninstalling the app deletes them.

Builds are signed with a private key held in the `SIGNING_KEY` Actions secret. Never commit it.
Only install APKs from this repository's own Releases page.

## Updates

When a newer release exists, the app shows an Update button. It downloads the APK from this repository and Android asks you to confirm the install. Your closet is kept.

## Backup

Closet tab > Back up my closet saves everything, photos included, to one file. Restore a backup adds it back. The file is not encrypted, so store it somewhere private.

## Weather

"What should I wear today?" sends your approximate location (or the city you type) to [Open-Meteo](https://open-meteo.com) to get the forecast. Weather data by Open-Meteo.com (CC BY 4.0); its free service is for non-commercial use. Location is optional.

## Adding without a photo

**Search online** on the Closet tab finds pictures with Bing image search. You can also share pictures to My Wardrobe from other apps.

## Settings, fit boards and the widget

Settings (top right) holds appearance, temperature units, backup and updates. Share opens a fit board you can recolor and rearrange. The home screen widget shows an outfit from your closet.
