package com.orgoth02.wardrobe;

import android.graphics.Bitmap;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

/**
 * Reads the lettering on an item at three sizes. A single read often gets one letter wrong,
 * and the same mistake rarely shows up at another size.
 */
final class PrintReader {
    /** Returns the reading most sizes agree on, or failing that the surest one. Not for the main thread. */
    static String read(Bitmap picture) throws Exception {
        TextRecognizer reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        try {
            float larger = Math.min(2f, 2400f / Math.max(picture.getWidth(), picture.getHeight()));
            float[] sizes = {1f, Math.max(1f, larger), 0.6f};
            String[] texts = new String[sizes.length], keys = new String[sizes.length];
            float[] sure = new float[sizes.length];
            for (int i = 0; i < sizes.length; i++) {
                Bitmap view = sizes[i] == 1f ? picture : Bitmap.createScaledBitmap(picture,
                        Math.round(picture.getWidth() * sizes[i]), Math.round(picture.getHeight() * sizes[i]), true);
                Text text = Tasks.await(reader.process(InputImage.fromBitmap(view, 0)));
                texts[i] = text.getText();
                keys[i] = texts[i].toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "");
                float total = 0;
                int letters = 0;
                for (Text.TextBlock block : text.getTextBlocks())
                    for (Text.Line line : block.getLines()) {
                        total += line.getConfidence() * line.getText().length();
                        letters += line.getText().length();
                    }
                sure[i] = letters == 0 ? 0 : total / letters;
            }
            int best = 0, bestVotes = -1;
            for (int i = 0; i < sizes.length; i++) {
                int votes = 0;
                for (String other : keys)
                    if (!keys[i].isEmpty() && keys[i].equals(other)) votes++;
                if (votes > bestVotes || (votes == bestVotes && sure[i] > sure[best])) {
                    best = i;
                    bestVotes = votes;
                }
            }
            return texts[best];
        } finally {
            reader.close();
        }
    }
}
