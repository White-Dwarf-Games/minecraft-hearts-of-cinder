package dev.noiverre.cinder;

import com.google.gson.JsonObject;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.recipe.Ingredient;
import net.minecraft.recipe.RecipeSerializer;
import net.minecraft.recipe.ShapedRecipe;
import net.minecraft.recipe.book.CraftingRecipeCategory;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.collection.DefaultedList;

import java.util.HashMap;
import java.util.Map;

public final class ConfigurableFaintHeartRecipe extends ShapedRecipe {
    private final String[] pattern;
    private final Map<String, String> key;

    public ConfigurableFaintHeartRecipe(Identifier id, String[] pattern, Map<String, String> key) {
        super(id, "", CraftingRecipeCategory.MISC, pattern[0].length(), pattern.length,
                createIngredients(pattern, key), new ItemStack(HeartsOfCinder.FAINT_HEART));
        this.pattern = pattern.clone();
        this.key = Map.copyOf(key);
    }

    private static DefaultedList<Ingredient> createIngredients(String[] pattern, Map<String, String> key) {
        int width = pattern[0].length();
        DefaultedList<Ingredient> ingredients = DefaultedList.ofSize(width * pattern.length, Ingredient.EMPTY);
        for (int y = 0; y < pattern.length; y++) {
            for (int x = 0; x < width; x++) {
                char symbol = pattern[y].charAt(x);
                if (symbol != ' ') {
                    String itemId = key.get(String.valueOf(symbol));
                    ingredients.set(x + y * width,
                            Ingredient.ofItems(Registries.ITEM.get(new Identifier(itemId))));
                }
            }
        }
        return ingredients;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return HeartsOfCinder.FAINT_HEART_RECIPE_SERIALIZER;
    }

    public static final class Serializer implements RecipeSerializer<ConfigurableFaintHeartRecipe> {
        @Override
        public ConfigurableFaintHeartRecipe read(Identifier id, JsonObject json) {
            return new ConfigurableFaintHeartRecipe(id, CinderConfig.faintHeartRecipePattern(),
                    CinderConfig.faintHeartRecipeKey());
        }

        @Override
        public ConfigurableFaintHeartRecipe read(Identifier id, PacketByteBuf buf) {
            int rowCount = buf.readVarInt();
            String[] pattern = new String[rowCount];
            for (int i = 0; i < rowCount; i++) pattern[i] = buf.readString(3);
            int keyCount = buf.readVarInt();
            Map<String, String> key = new HashMap<>();
            for (int i = 0; i < keyCount; i++) key.put(buf.readString(1), buf.readString(256));
            return new ConfigurableFaintHeartRecipe(id, pattern, key);
        }

        @Override
        public void write(PacketByteBuf buf, ConfigurableFaintHeartRecipe recipe) {
            buf.writeVarInt(recipe.pattern.length);
            for (String row : recipe.pattern) buf.writeString(row);
            buf.writeVarInt(recipe.key.size());
            recipe.key.forEach((symbol, itemId) -> {
                buf.writeString(symbol);
                buf.writeString(itemId);
            });
        }
    }
}
