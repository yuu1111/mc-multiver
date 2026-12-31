package example.v1_12_2.datagen.lang;

import example.datagen.lang.Translations;

import net.minecraft.client.resources.I18n;

public final class TranslationsImpl implements Translations {
    @Override
    public String greeting(String version) {
        return I18n.format("hello_multiver.greeting", version);
    }
}
