package com.kicobicn.TPATools.util;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.concurrent.CompletableFuture;

/**
 * 26.4 起 Brigadier 的 {@code .suggests()} 只接受「可识别的补全器」：
 * 自定义补全必须是 {@link net.minecraft.commands.suggestions.CustomSuggestion}
 * （其 {@code BrigadierWrapper}）或 {@code SerializableCustomSuggestion}，
 * 直接传普通 lambda 会在构建补全树时抛
 * {@code UnsupportedOperationException: Invalid suggestion type ...}，客户端卡死。
 *
 * <p>本类把「需要玩家信息的动态补全」包装成 server-only 的自定义补全：
 * 服务端自己计算候选，客户端只负责显示，不需要把补全器序列化到客户端。</p>
 */
public final class SuggestionHelper {

    /** 动态补全的实现：拿到服务端、当前玩家和 brigadier 的 builder。 */
    @FunctionalInterface
    public interface PlayerSuggestions {
        CompletableFuture<Suggestions> suggest(MinecraftServer server, ServerPlayer player, SuggestionsBuilder builder)
                throws CommandSyntaxException;
    }

    private SuggestionHelper() {
    }

    /**
     * 把「按玩家动态生成候选」的逻辑包装成 26.4 可接受的 {@link SuggestionProvider}。
     * 命令源不是玩家（例如控制台）时返回空候选，不抛异常。
     */
    public static SuggestionProvider<CommandSourceStack> forPlayer(PlayerSuggestions suggestions) {
        return SuggestionProviders.serverOnly((server, context, builder) -> {
            Entity entity = context.getSource().entity();
            if (entity instanceof ServerPlayer player) {
                return suggestions.suggest(server, player, builder);
            }
            return builder.buildFuture();
        });
    }
}
