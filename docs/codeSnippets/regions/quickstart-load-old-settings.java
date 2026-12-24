import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.fix.DataFixerContext;
import de.splatgames.aether.datafixers.api.fix.FixRegistrar;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.core.bootstrap.DataFixerRuntimeFactory;

public final class LoadOldSettings {

    static final TypeReference SETTINGS = new TypeReference("settings");

    static final class RenameThemeField implements DataFix<JsonElement> {
        @Override public String name() { return "rename-theme-field"; }

        @Override
        public DataVersion fromVersion() {
            return new DataVersion(1);
        }

        @Override
        public DataVersion toVersion() {
            return new DataVersion(2);
        }

        @Override
        public Dynamic<JsonElement> apply(TypeReference type,
                Dynamic<JsonElement> settings, DataFixerContext context) {
            Dynamic<JsonElement> theme = settings.get("colorScheme");
            return theme == null ? settings
                    : settings.remove("colorScheme").set("theme", theme);
        }
    }

    static final class SettingsMigrations implements DataFixerBootstrap {
        @Override public void registerSchemas(SchemaRegistry schemas) { }
        @Override public void registerFixes(FixRegistrar fixes) {
            fixes.register(SETTINGS, new RenameThemeField());
        }
    }

    public static void main(String[] args) {
        JsonElement old = JsonParser.parseString(
                "{\"colorScheme\":\"dark\",\"fontSize\":14}");
        TaggedDynamic settings = new TaggedDynamic(
                SETTINGS, new Dynamic<>(GsonOps.INSTANCE, old));

        AetherDataFixer fixer = new DataFixerRuntimeFactory()
                .create(new DataVersion(2), new SettingsMigrations());
        TaggedDynamic current = fixer.update(
                settings, new DataVersion(1), new DataVersion(2));

        System.out.println(current.value().value());
    }
}
