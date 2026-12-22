package com.kicobicn.TPATools.chat;

import com.kicobicn.TPATools.Commands.HomeHandler;
import com.kicobicn.TPATools.Commands.TPAHandler;
import com.kicobicn.TPATools.Commands.WarpHandler;
import com.kicobicn.TPATools.config.ModConfigs;
import com.kicobicn.TPATools.gui.ChestMenus;
import com.kicobicn.TPATools.util.ModUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.network.chat.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.net.URI;
import java.util.*;

public class ModChatMenus {

    public static class HomeMenus {

        public static void showInvitesMenu(ServerPlayer player) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openInvitesMenu(player, 0);
                return;
            }
            List<HomeHandler.InviteRequest> invites = HomeHandler.getPendingInvites(player);
            MutableComponent menu = Component.literal("");
            menu.append(Component.literal("====== TPATools - Home/invite ======\n")
                            .withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback("menu.tpatools.home.title.invites",
                            "        - Pending Home Invitations -\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(Component.literal("\n"));

            if (invites.isEmpty()) {
                menu.append(ModUtils.translateWithFallback("menu.tpatools.home.invite_empty",
                                "No pending home invitations.")
                        .withStyle(ChatFormatting.GRAY))
                        .append(Component.literal("\n"));
            } else {
                for (HomeHandler.InviteRequest invite : invites) {
                    menu.append(ModUtils.translateWithFallback("command.tpatools.home.invite.receive_info",
                                    "%s invites you to visit their home '%s'.", invite.senderName, invite.homeName)
                            .withStyle(ChatFormatting.GRAY))
                            .append(Component.literal(" "))
                            .append(createI18nButton("menu.tpatools.home.button.accept",
                                    "menu.tpatools.home.hover.accept",
                                    "/home invite accept " + invite.senderName,
                                    ChatFormatting.GREEN,
                                    true))
                            .append(Component.literal(" "))
                            .append(createI18nButton("menu.tpatools.home.button.deny",
                                    "menu.tpatools.home.hover.deny",
                                    "/home invite deny " + invite.senderName,
                                    ChatFormatting.RED,
                                    true))
                            .append(Component.literal("\n"));
                }
            }
            menu.append(Component.literal("=============================\n")
                    .withStyle(ChatFormatting.GOLD));
            player.sendSystemMessage(menu);
        }

        public static void showHomeMenu(ServerPlayer player) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openHomeMenu(player);
                return;
            }
            MutableComponent menu = Component.literal("");

            // 标题
            menu.append(Component.literal("====== TPATools - Home ======\n")
                            .withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback("menu.tpatools.home.title.main", "        -Home menu -\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(Component.literal("\n"));

                    // 按钮
                    menu.append(createI18nButton("menu.tpatools.home.button.sethome",
                                    "menu.tpatools.home.hover.sethome",
                                    "/home set ",
                                    ChatFormatting.GREEN,
                                    false))
                            .append(Component.literal("\n"));
            
                    menu.append(createI18nButton("menu.tpatools.home.button.managehome",
                                    "menu.tpatools.home.hover.managehome",
                                    "/home list",
                                    ChatFormatting.AQUA,
                                    true))
                            .append(Component.literal(" "))
                            .append(createI18nButton("menu.tpatools.home.button.visitother",
                                    "menu.tpatools.home.hover.visitother",
                                    "/home otherlist",
                                    ChatFormatting.AQUA,
                                    true))
                            .append(Component.literal("\n"));
            
                    menu.append(createI18nButton("menu.tpatools.home.button.sharedouthomes",
                                    "menu.tpatools.home.hover.sharedouthomes",
                                    "/home sharelist out",
                                    ChatFormatting.AQUA,
                                    true))
                            .append(Component.literal(" "))
                            .append(createI18nButton("menu.tpatools.home.button.sharedinhomes",
                                    "menu.tpatools.home.hover.sharedinhomes",
                                    "/home sharelist in",
                                    ChatFormatting.AQUA,
                                    true))
                            .append(Component.literal("\n"));
            // 分割线
            menu.append(Component.literal("==============================\n")
                    .withStyle(ChatFormatting.GOLD));

            player.sendSystemMessage(menu);
        }

        /**
         * 玩家选择器（聊天栏形式）：列出可操作玩家，点击后执行完整指令。
         * 箱子样式下转发给箱子菜单的玩家选择器。
         */
        public static void showHomePlayerSelector(ServerPlayer player, String action, String homeName, int page) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openHomePlayerSelector(player, action, homeName, page);
                return;
            }
            Map<String, HomeHandler.Home> homes = HomeHandler.playerHomes.get(player.getUUID());
            if (homes == null || !homes.containsKey(homeName)) {
                player.sendSystemMessage(ModUtils.translateWithFallback(
                        "command.tpatools.home.not_found", "Home %s not found!", homeName));
                return;
            }
            HomeHandler.Home home = homes.get(homeName);
            MinecraftServer server = player.level().getServer();

            MutableComponent menu = Component.literal("");
            String titleKey = switch (action) {
                case "share" -> "menu.tpatools.chest.title.select_share_player";
                case "invite" -> "menu.tpatools.chest.title.select_invite_player";
                default -> "menu.tpatools.chest.title.select_unshare_player";
            };
            String titleFallback = switch (action) {
                case "share" -> "Select a Player to Share With";
                case "invite" -> "Select a Player to Invite";
                default -> "Select a Player to Unshare";
            };
            menu.append(Component.literal("====== TPATools - " + action + " ======\n")
                            .withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback(titleKey, titleFallback)
                            .withStyle(ChatFormatting.WHITE))
                    .append(Component.literal("\n"));

            if ("unshare".equals(action)) {
                for (UUID uuid : home.sharedPlayers) {
                    String storedName = home.sharedPlayerNames != null ? home.sharedPlayerNames.get(uuid) : null;
                    String name = ModUtils.resolvePlayerName(uuid, storedName);
                    Component lore = ModUtils.translateWithFallback("menu.tpatools.chest.lore.select_unshare",
                            "Left click: Revoke %s's access to '%s'", name, homeName);
                    menu.append(createI18nButton("menu.tpatools.home.button.revoke_player_share",
                                    "menu.tpatools.home.hover.revoke_player_share",
                                    "/home unshare " + ModUtils.quoteCommandArgument(name)
                                            + " " + ModUtils.quoteCommandArgument(homeName),
                                    ChatFormatting.YELLOW,
                                    true,
                                    name))
                            .append(Component.literal(" "))
                            .append(lore)
                            .append(Component.literal("\n"));
                }
                if (home.sharedPlayers.isEmpty()) {
                    menu.append(ModUtils.translateWithFallback("menu.tpatools.chest.no_players",
                                    "No selectable players.")
                            .withStyle(ChatFormatting.GRAY))
                            .append(Component.literal("\n"));
                }
            } else {
                int shown = 0;
                for (ServerPlayer target : server.getPlayerList().getPlayers()) {
                    if (target.getUUID().equals(player.getUUID())) {
                        continue;
                    }
                    if ("share".equals(action) && home.sharedPlayers.contains(target.getUUID())) {
                        continue;
                    }
                    String name = target.getName().getString();
                    Component lore = "share".equals(action)
                            ? ModUtils.translateWithFallback("menu.tpatools.chest.lore.select_share",
                                    "Left click: Share home '%s' with %s", homeName, name)
                            : ModUtils.translateWithFallback("menu.tpatools.chest.lore.select_invite",
                                    "Left click: Invite %s to visit '%s'", name, homeName);
                    String cmd = ("share".equals(action) ? "/home share " : "/home invite invite ")
                            + ModUtils.quoteCommandArgument(name) + " " + ModUtils.quoteCommandArgument(homeName);
                    menu.append(createButton(Component.literal("[" + name + "]").withStyle(ChatFormatting.AQUA),
                                    lore,
                                    cmd,
                                    ChatFormatting.AQUA,
                                    true))
                            .append(Component.literal(" "))
                            .append(lore)
                            .append(Component.literal("\n"));
                    shown++;
                }
                if (shown == 0) {
                    menu.append(ModUtils.translateWithFallback("menu.tpatools.chest.no_players",
                                    "No selectable players.")
                            .withStyle(ChatFormatting.GRAY))
                            .append(Component.literal("\n"));
                }
            }
            menu.append(Component.literal("=============================\n")
                    .withStyle(ChatFormatting.GOLD));
            player.sendSystemMessage(menu);
        }

        public static void showOwnHomesList(ServerPlayer player, int page) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openOwnHomesList(player, page);
                return;
            }
            Map<String, HomeHandler.Home> homes = HomeHandler.playerHomes.get(player.getUUID());
            if (homes == null || homes.isEmpty()) {
                player.sendSystemMessage(ModUtils.translateWithFallback(
                        "command.tpatools.home.list_empty", "You have no homes set."));
                return;
            }

            List<String> homeNames = new ArrayList<>(homes.keySet());
            int pageSize = 5;
            int totalPages = (int) Math.ceil((double) homeNames.size() / pageSize);
            page = Math.max(0, Math.min(page, totalPages - 1));

            MutableComponent menu = Component.literal("");

            // 标题
            menu.append(Component.literal("====== TPATools - Home/list ======\n")
                            .withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback("menu.tpatools.home.title.homelist", "        - Your Current Homes -\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(Component.literal("\n"));

            // 显示当前页的家
            int startIndex = page * pageSize;
            int endIndex = Math.min(startIndex + pageSize, homeNames.size());

            for (int i = startIndex; i < endIndex; i++) {
                String homeName = homeNames.get(i);
                HomeHandler.Home home = homes.get(homeName);

                menu.append(Component.literal("- " + homeName + "\n")
                        .withStyle(ChatFormatting.WHITE));

                String position = String.format("%s (x=%.2f, y=%.2f, z=%.2f)",
                        home.position.dimension, home.position.x, home.position.y, home.position.z);
                menu.append(Component.literal("  " + position + "\n")
                        .withStyle(ChatFormatting.GRAY));

                                // 按钮行
                                MutableComponent buttons = Component.literal(" ");
                                buttons.append(createI18nButton("menu.tpatools.home.button.teleport",
                                                "menu.tpatools.home.hover.teleport",
                                                "/home tp " + homeName,
                                                ChatFormatting.GREEN,
                                                true))
                                        .append(Component.literal(" "));
                                buttons.append(createI18nButton("menu.tpatools.home.button.rename",
                                                "menu.tpatools.home.hover.rename",
                                                "/home rename " + homeName + " ",
                                                ChatFormatting.YELLOW,
                                                false))
                                        .append(Component.literal(" "));

                                // 公开/私密按钮
                                Map<String, HomeHandler.PublicHomeInfo> publicHomes = HomeHandler.publicHomesByOwner.get(player.getUUID().toString());
                                boolean isPublic = publicHomes != null && publicHomes.containsKey(homeName);
                                String publicCommand = isPublic ? "/home private " + homeName : "/home public " + homeName;
                                String publicText = isPublic ? "menu.tpatools.home.button.setprivate" : "menu.tpatools.home.button.setpublic";
                                String publicHover = isPublic ? "menu.tpatools.home.hover.setprivate" : "menu.tpatools.home.hover.setpublic";
                                ChatFormatting publicColor = isPublic ? ChatFormatting.RED : ChatFormatting.GREEN;

                                buttons.append(createI18nButton(publicText,
                                                publicHover,
                                                publicCommand,
                                                publicColor,
                                                true))
                                        .append(Component.literal(" "));

                                // 分享按钮
                                int sharedCount = home.sharedPlayers.size();
                                buttons.append(createI18nButtonWithHoverArgs("menu.tpatools.home.button.share",
                                                "menu.tpatools.home.hover.share",
                                                "/home share " + ModUtils.quoteCommandArgument(homeName),
                                                ChatFormatting.AQUA,
                                                true,
                                                new Object[]{sharedCount},
                                                new Object[]{sharedCount}))
                                        .append(Component.literal(" "));

                                buttons.append(createI18nButton("menu.tpatools.home.button.invite",
                                                "menu.tpatools.home.hover.invite",
                                                "/home invite invite " + ModUtils.quoteCommandArgument(homeName),
                                                ChatFormatting.LIGHT_PURPLE,
                                                true))
                                        .append(Component.literal(" "));

                                buttons.append(createI18nButton("menu.tpatools.home.button.delete",
                                                "menu.tpatools.home.hover.delete",
                                                "/home remove " + homeName,
                                                ChatFormatting.RED,
                                                true))
                                        .append(Component.literal(" "));
                menu.append(buttons).append(Component.literal("\n"));
            }

            // 分页系统
            if (totalPages > 1) {
                menu.append(Component.literal("=============================\n")
                        .withStyle(ChatFormatting.GOLD));

                MutableComponent pagination = Component.literal(" ");
                pagination.append(createI18nButton("menu.tpatools.home.button.previouspage",
                                "menu.tpatools.home.hover.previouspage",
                                "/home list page " + Math.max(0, page - 1),
                                ChatFormatting.GRAY,
                                true))
                        .append(Component.literal(" - " + (page + 1) + "/" + totalPages + " - "))
                        .append(createI18nButton("menu.tpatools.home.button.nextpage",
                                "menu.tpatools.home.hover.nextpage",
                                "/home list page " + Math.min(totalPages - 1, page + 1),
                                ChatFormatting.GRAY,
                                true));

                menu.append(pagination).append(Component.literal("\n"));
            } else {
                menu.append(Component.literal("=============================\n")
                        .withStyle(ChatFormatting.GOLD));
            }

            player.sendSystemMessage(menu);
        }

        public static void showSharedOutList(ServerPlayer player, int page) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openSharedOutList(player, page);
                return;
            }
            Map<String, HomeHandler.Home> homes = HomeHandler.playerHomes.get(player.getUUID());
            if (homes == null || homes.isEmpty()) {
                player.sendSystemMessage(ModUtils.translateWithFallback(
                        "command.tpatools.sharelist.out_empty", "You have not shared any homes."));
                return;
            }

            List<String> sharedHomeNames = new ArrayList<>();
            for (Map.Entry<String, HomeHandler.Home> entry : homes.entrySet()) {
                if (!entry.getValue().sharedPlayers.isEmpty()) {
                    sharedHomeNames.add(entry.getKey());
                }
            }

            if (sharedHomeNames.isEmpty()) {
                player.sendSystemMessage(ModUtils.translateWithFallback(
                        "command.tpatools.sharelist.out_empty", "You have not shared any homes."));
                return;
            }

            int pageSize = 5;
            int totalPages = (int) Math.ceil((double) sharedHomeNames.size() / pageSize);
            page = Math.max(0, Math.min(page, totalPages - 1));

            MutableComponent menu = Component.literal("");

            // 标题
            menu.append(Component.literal("====== TPATools - Home/sharelist/out =====\n")
                            .withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback("menu.tpatools.home.title.sharelist_out", "        - Homes You've Shared -\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(Component.literal("\n"));

            // 显示当前页的分享家
            int startIndex = page * pageSize;
            int endIndex = Math.min(startIndex + pageSize, sharedHomeNames.size());

            for (int i = startIndex; i < endIndex; i++) {
                String homeName = sharedHomeNames.get(i);
                HomeHandler.Home home = homes.get(homeName);

                menu.append(Component.literal("- " + homeName + "\n")
                        .withStyle(ChatFormatting.WHITE));

                String position = String.format("%s (x=%.2f, y=%.2f, z=%.2f)",
                        home.position.dimension, home.position.x, home.position.y, home.position.z);
                menu.append(Component.literal("  " + position + "\n")
                        .withStyle(ChatFormatting.GRAY));

                // 显示分享的玩家
                List<String> sharedPlayerNames = new ArrayList<>();
                MinecraftServer server = player.level().getServer();

                for (UUID uuid : home.sharedPlayers) {
                    String storedName = home.sharedPlayerNames != null ? home.sharedPlayerNames.get(uuid) : null;
                    sharedPlayerNames.add(ModUtils.resolvePlayerName(uuid, storedName));
                }

                menu.append(ModUtils.translateWithFallback("menu.tpatools.home.list.shared_with",
                                "  Shared with: %s\n", String.join(" ", sharedPlayerNames))
                        .withStyle(ChatFormatting.GRAY));

                // 每个分享玩家一个“取消分享”按钮（直接执行完整指令，支持离线玩家名）
                if (!home.sharedPlayers.isEmpty()) {
                    MutableComponent revokeRow = Component.literal("  ");
                    for (int idx = 0; idx < home.sharedPlayers.size(); idx++) {
                        String sharedName = sharedPlayerNames.get(idx);
                        String cmd = "/home unshare " + ModUtils.quoteCommandArgument(sharedName)
                                + " " + ModUtils.quoteCommandArgument(homeName);
                        revokeRow.append(createI18nButton("menu.tpatools.home.button.revoke_player_share",
                                        "menu.tpatools.home.hover.revoke_player_share",
                                        cmd,
                                        ChatFormatting.YELLOW,
                                        true,
                                        sharedName))
                                .append(Component.literal(" "));
                    }
                    menu.append(revokeRow).append(Component.literal("\n"));
                }

                // 按钮行
                MutableComponent buttons = Component.literal("  ");
                buttons.append(createI18nButton("menu.tpatools.home.button.cancelallshare",
                                "menu.tpatools.home.hover.cancelallshare",
                                "/home unshare " + ModUtils.quoteCommandArgument(homeName),
                                ChatFormatting.RED,
                                true))
                        .append(Component.literal("\n\n"));

                menu.append(buttons);
            }

            // 分页系统
            if (totalPages > 1) {
                menu.append(Component.literal("=============================\n")
                        .withStyle(ChatFormatting.GOLD));

                MutableComponent pagination = Component.literal(" ");
                pagination.append(createI18nButton("menu.tpatools.home.button.previouspage",
                                "menu.tpatools.home.hover.previouspage",
                                "/home sharelist out page " + Math.max(0, page - 1),
                                ChatFormatting.GRAY,
                                true))
                        .append(Component.literal(" - " + (page + 1) + "/" + totalPages + " - "))
                        .append(createI18nButton("menu.tpatools.home.button.nextpage",
                                "menu.tpatools.home.hover.nextpage",
                                "/home sharelist out page " + Math.min(totalPages - 1, page + 1),
                                ChatFormatting.GRAY,
                                true));

                menu.append(pagination).append(Component.literal("\n"));
            } else {
                menu.append(Component.literal("=============================\n")
                        .withStyle(ChatFormatting.GOLD));
            }

            player.sendSystemMessage(menu);
        }

        public static void showPublicHomesList(ServerPlayer player, int page) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openPublicHomesList(player, page);
                return;
            }
            List<HomeHandler.PublicHomeInfo> entries = new ArrayList<>();
            Set<String> seen = new HashSet<>();

            // 1) 公开的家
            for (Map<String, HomeHandler.PublicHomeInfo> ownerHomes : HomeHandler.publicHomesByOwner.values()) {
                for (HomeHandler.PublicHomeInfo info : ownerHomes.values()) {
                    if (seen.add(info.ownerUUID + ":" + info.homeName)) {
                        entries.add(new HomeHandler.PublicHomeInfo(info.ownerUUID,
                                ModUtils.resolvePlayerName(info.ownerUUID, info.ownerName), info.homeName));
                    }
                }
            }

            // 2) 别人分享给我的家（此前 otherlist 里看不到）
            MinecraftServer server = player.level().getServer();
            for (Map.Entry<UUID, Map<String, HomeHandler.Home>> ownerEntry : HomeHandler.playerHomes.entrySet()) {
                UUID ownerUUID = ownerEntry.getKey();
                if (ownerUUID.equals(player.getUUID())) {
                    continue;
                }
                for (Map.Entry<String, HomeHandler.Home> homeEntry : ownerEntry.getValue().entrySet()) {
                    if (!homeEntry.getValue().sharedPlayers.contains(player.getUUID())) {
                        continue;
                    }
                    if (seen.add(ownerUUID + ":" + homeEntry.getKey())) {
                        String ownerName = ModUtils.resolvePlayerName(ownerUUID, homeEntry.getValue().ownerName);
                        entries.add(new HomeHandler.PublicHomeInfo(ownerUUID, ownerName, homeEntry.getKey()));
                    }
                }
            }

            if (entries.isEmpty()) {
                player.sendSystemMessage(ModUtils.translateWithFallback(
                        "command.tpatools.home.otherlist_empty", "No public or shared homes available."));
                return;
            }

            int pageSize = 5;
            int totalPages = (int) Math.ceil((double) entries.size() / pageSize);
            page = Math.max(0, Math.min(page, totalPages - 1));

            MutableComponent menu = Component.literal("");
            menu.append(Component.literal("====== TPATools - Home/otherlist ======\n")
                            .withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback("menu.tpatools.home.title.otherlist", "        - Public Homes Available -\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(Component.literal("\n"));

            int startIndex = page * pageSize;
            int endIndex = Math.min(startIndex + pageSize, entries.size());

            for (int i = startIndex; i < endIndex; i++) {
                HomeHandler.PublicHomeInfo info = entries.get(i);
                Map<String, HomeHandler.Home> ownerHomes = HomeHandler.playerHomes.get(info.ownerUUID);
                if (ownerHomes == null || !ownerHomes.containsKey(info.homeName)) {
                    continue;
                }
                HomeHandler.Home home = ownerHomes.get(info.homeName);

                menu.append(ModUtils.translateWithFallback("menu.tpatools.home.list.public_entry",
                                "- %s (owner: %s)\n", info.homeName, info.ownerName)
                        .withStyle(ChatFormatting.WHITE));

                String position = String.format("%s (x=%.2f, y=%.2f, z=%.2f)",
                        home.position.dimension, home.position.x, home.position.y, home.position.z);
                menu.append(Component.literal("  " + position + "\n")
                        .withStyle(ChatFormatting.GRAY));

                menu.append(Component.literal("  "))
                        .append(createI18nButton("menu.tpatools.home.button.teleport",
                                "menu.tpatools.home.hover.teleport",
                                "/home otherhome " + info.ownerName + ":" + info.homeName,
                                ChatFormatting.GREEN,
                                true))
                        .append(Component.literal("\n\n"));
            }

            if (totalPages > 1) {
                menu.append(Component.literal("=============================\n")
                        .withStyle(ChatFormatting.GOLD));

                MutableComponent pagination = Component.literal(" ");
                pagination.append(createI18nButton("menu.tpatools.home.button.previouspage",
                                "menu.tpatools.home.hover.previouspage",
                                "/home otherlist page " + Math.max(0, page - 1),
                                ChatFormatting.GRAY,
                                true))
                        .append(Component.literal(" - " + (page + 1) + "/" + totalPages + " - "))
                        .append(createI18nButton("menu.tpatools.home.button.nextpage",
                                "menu.tpatools.home.hover.nextpage",
                                "/home otherlist page " + Math.min(totalPages - 1, page + 1),
                                ChatFormatting.GRAY,
                                true));

                menu.append(pagination).append(Component.literal("\n"));
            } else {
                menu.append(Component.literal("=============================\n")
                        .withStyle(ChatFormatting.GOLD));
            }

            player.sendSystemMessage(menu);
        }

        public static void showSharedInList(ServerPlayer player, int page) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openSharedInList(player, page);
                return;
            }
            List<HomeHandler.Home> sharedHomes = new ArrayList<>();
            List<String> ownerNames = new ArrayList<>();
            Set<UUID> ownerUUIDsToResolve = new LinkedHashSet<>();
            List<Map.Entry<UUID, String>> matchedHomes = new ArrayList<>();

            for (Map.Entry<UUID, Map<String, HomeHandler.Home>> entry : HomeHandler.playerHomes.entrySet()) {
                UUID ownerUUID = entry.getKey();
                if (!ownerUUID.equals(player.getUUID())) {
                    for (Map.Entry<String, HomeHandler.Home> homeEntry : entry.getValue().entrySet()) {
                        if (homeEntry.getValue().sharedPlayers.contains(player.getUUID())) {
                            sharedHomes.add(homeEntry.getValue());
                            matchedHomes.add(Map.entry(ownerUUID, homeEntry.getKey()));
                            ownerUUIDsToResolve.add(ownerUUID);
                        }
                    }
                }
            }

// ✅ 批量解析名称（每个 UUID 只查一次）
            MinecraftServer server = player.level().getServer();
            Map<UUID, String> nameCache = new HashMap<>();
            for (UUID uuid : ownerUUIDsToResolve) {
                Map<String, HomeHandler.Home> ownerHomes = HomeHandler.playerHomes.get(uuid);
                String storedOwnerName = null;
                if (ownerHomes != null) {
                    for (HomeHandler.Home h : ownerHomes.values()) {
                        if (h.ownerName != null) {
                            storedOwnerName = h.ownerName;
                            break;
                        }
                    }
                }
                nameCache.put(uuid, ModUtils.resolvePlayerName(uuid, storedOwnerName));
            }

// ✅ 组装结果
            for (Map.Entry<UUID, String> match : matchedHomes) {
                ownerNames.add(nameCache.get(match.getKey()) + ":" + match.getValue());
            }

            if (sharedHomes.isEmpty()) {
                player.sendSystemMessage(ModUtils.translateWithFallback(
                        "command.tpatools.sharelist.in_empty", "No homes are shared with you."));
                return;
            }

            int pageSize = 5;
            int totalPages = (int) Math.ceil((double) sharedHomes.size() / pageSize);
            page = Math.max(0, Math.min(page, totalPages - 1));

            MutableComponent menu = Component.literal("");

            // 标题
            menu.append(Component.literal("====== TPATools - Home/sharelist/in ======\n")
                            .withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback("menu.tpatools.home.title.sharelist_in", "        - Homes Shared With You -\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(Component.literal("\n"));

            // 显示当前页的分享家
            int startIndex = page * pageSize;
            int endIndex = Math.min(startIndex + pageSize, sharedHomes.size());

            for (int i = startIndex; i < endIndex; i++) {
                HomeHandler.Home home = sharedHomes.get(i);
                String ownerHomeName = ownerNames.get(i);

                String[] parts = ownerHomeName.split(":", 2);
                String ownerName = parts[0];
                String homeName = parts[1];

                menu.append(ModUtils.translateWithFallback("menu.tpatools.home.list.shared_in_entry",
                                "- %s (owner: %s)\n", homeName, ownerName)
                        .withStyle(ChatFormatting.WHITE));

                String position = String.format("%s (x=%.2f, y=%.2f, z=%.2f)",
                        home.position.dimension, home.position.x, home.position.y, home.position.z);
                menu.append(Component.literal("  " + position + "\n")
                        .withStyle(ChatFormatting.GRAY));

                // 传送按钮
                menu.append(Component.literal("  "))
                        .append(createI18nButton("menu.tpatools.home.button.teleport",
                                "menu.tpatools.home.hover.teleport",
                                "/home otherhome " + ownerHomeName,
                                ChatFormatting.GREEN,
                                true))
                        .append(Component.literal("\n\n"));
            }

            // 分页系统
            if (totalPages > 1) {
                menu.append(Component.literal("=============================\n")
                        .withStyle(ChatFormatting.GOLD));

                MutableComponent pagination = Component.literal(" ");
                pagination.append(createI18nButton("menu.tpatools.home.button.previouspage",
                                "menu.tpatools.home.hover.previouspage",
                                "/home sharelist in page " + Math.max(0, page - 1),
                                ChatFormatting.GRAY,
                                true))
                        .append(Component.literal(" - " + (page + 1) + "/" + totalPages + " - "))
                        .append(createI18nButton("menu.tpatools.home.button.nextpage",
                                "menu.tpatools.home.hover.nextpage",
                                "/home sharelist in page " + Math.min(totalPages - 1, page + 1),
                                ChatFormatting.GRAY,
                                true));

                menu.append(pagination).append(Component.literal("\n"));
            } else {
                menu.append(Component.literal("=============================\n")
                        .withStyle(ChatFormatting.GOLD));
            }

            player.sendSystemMessage(menu);
        }
    }

    public static class ConfigMenus {

        public static void showSettingsMenu(ServerPlayer player) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openSettingsMenu(player);
                return;
            }
            showSettingsMenuChat(player);
        }

        public static void showSettingsMenuChat(ServerPlayer player) {
            MutableComponent menu = Component.literal("");

            // 标题
            menu.append(Component.literal("====== TPATools - setting ======\n")
                            .withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.title.main", "TPATools Control Panel\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(Component.literal("\n"));

            // 按钮
            if (CommandPermissionLevels.LEVEL_GAMEMASTERS.check(player.permissions())) {
                menu.append(createI18nButton("menu.tpatools.config.button.configmenu",
                                "menu.tpatools.config.hover.configmenu",
                                "/tpatools configs",
                                ChatFormatting.AQUA,
                                true))
                        .append(Component.literal(" "))
                        .append(createI18nButton("menu.tpatools.config.button.debugmode",
                                "menu.tpatools.config.hover.debugmode",
                                "/tpatools debug",
                                ChatFormatting.YELLOW,
                                true))
                        .append(Component.literal(" "));
                }

                    menu.append(createI18nButton("menu.tpatools.config.button.about",
                            "menu.tpatools.config.hover.about",
                            "/tpatools about",
                            ChatFormatting.LIGHT_PURPLE,
                            true))
                    .append(Component.literal("\n"));
            // 分割线
            menu.append(Component.literal("=============================\n")
                    .withStyle(ChatFormatting.GOLD));

            player.sendSystemMessage(menu);
        }

        private static MutableComponent sectionTitle(String key, String fallback) {
            return Component.literal("")
                    .append(Component.literal("▌ ").withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback(key, fallback).withStyle(ChatFormatting.GOLD))
                    .append(Component.literal("\n"));
        }

        private static MutableComponent onOff(boolean value) {
            return ModUtils.translateWithFallback(
                    value ? "menu.tpatools.config.value.enabled" : "menu.tpatools.config.value.disabled",
                    value ? "Enabled" : "Disabled");
        }

        public static void showConfigsMenu(ServerPlayer player) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openConfigsMenu(player);
                return;
            }
            MutableComponent menu = Component.literal("");
            menu.append(Component.literal("====== TPATools - setting ======\n")
                            .withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.title.main", "TPATools Control Panel")
                            .withStyle(ChatFormatting.WHITE))
                    .append(Component.literal("\n"))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.overview.tip",
                            "Click an item to open its settings. The current value is shown on the button.")
                            .withStyle(ChatFormatting.GRAY))
                    .append(Component.literal("\n"));

            menu.append(sectionTitle("menu.tpatools.config.category.basic", "Basic"));
            menu.append(createI18nButton("menu.tpatools.config.button.setlanguage_overview",
                            "menu.tpatools.config.hover.setlanguage",
                            "/tpatools configs setlanguage", ChatFormatting.AQUA, true,
                            ModConfigs.getDefaultLanguage()))
                    .append(Component.literal(" "));
            menu.append(createI18nButton("menu.tpatools.config.button.needop_overview",
                            "menu.tpatools.config.hover.needop_menu",
                            "/tpatools configs needop", ChatFormatting.AQUA, true))
                    .append(Component.literal(" "));
            menu.append(createI18nButton("menu.tpatools.config.button.enable_overview",
                            "menu.tpatools.config.hover.enable_menu",
                            "/tpatools configs enable", ChatFormatting.AQUA, true))
                    .append(Component.literal(" "));
            menu.append(createI18nButton("menu.tpatools.config.button.menustyle_overview",
                            "menu.tpatools.config.hover.menustyle",
                            "/tpatools configs menustyle", ChatFormatting.AQUA, true,
                            ModConfigs.getMenuStyle()))
                    .append(Component.literal(" "));
            menu.append(createI18nButton("menu.tpatools.config.button.fakeplayer_overview",
                            "menu.tpatools.config.hover.fakeplayerpermission",
                            "/tpatools configs fakeplayerpermission", ChatFormatting.AQUA, true,
                            ModConfigs.getFakePlayerPermission()))
                    .append(Component.literal(" "));
            menu.append(createI18nButton("menu.tpatools.config.button.fakeplayerwhitelist_overview",
                            "menu.tpatools.config.hover.fakeplayerwhitelist",
                            "/tpatools configs fakeplayerwhitelist", ChatFormatting.AQUA, true,
                            ModConfigs.getFakePlayerWhitelist().size()))
                    .append(Component.literal(" "));
            menu.append(createI18nButton("menu.tpatools.config.button.debug_overview",
                            "menu.tpatools.config.hover.debugvalue",
                            "/tpatools debug", ChatFormatting.AQUA, true,
                            onOff(ModConfigs.isDebugEnabled())))
                    .append(Component.literal("\n"));

            menu.append(sectionTitle("menu.tpatools.config.category.teleport", "Teleport & Cooldowns"));
            menu.append(createI18nButton("menu.tpatools.config.button.tpacdtime_overview",
                            "menu.tpatools.config.hover.tpacdtime",
                            "/tpatools configs tpacdtime", ChatFormatting.WHITE, true,
                            ModConfigs.getCooldownTime() / 1000))
                    .append(Component.literal(" "));
            menu.append(createI18nButton("menu.tpatools.config.button.tpawaittime_overview",
                            "menu.tpatools.config.hover.tpawaittime",
                            "/tpatools configs tpawaittime", ChatFormatting.WHITE, true,
                            ModConfigs.getWaitSeconds()))
                    .append(Component.literal(" "));
            menu.append(createI18nButton("menu.tpatools.config.button.teleportneedtime_overview",
                            "menu.tpatools.config.hover.teleportneedtime",
                            "/tpatools configs teleportneedtime", ChatFormatting.WHITE, true,
                            onOff(ModConfigs.isTeleportNeedTime())))
                    .append(Component.literal(" "));
            menu.append(createI18nButton("menu.tpatools.config.button.teleportdelaytime_overview",
                            "menu.tpatools.config.hover.teleportdelaytime",
                            "/tpatools configs teleportdelaytime", ChatFormatting.WHITE, true,
                            ModConfigs.getTeleportDelayTime()))
                    .append(Component.literal(" "));
            menu.append(createI18nButton("menu.tpatools.config.button.safeteleport_overview",
                            "menu.tpatools.config.hover.safeteleport",
                            "/tpatools configs safeteleport", ChatFormatting.WHITE, true,
                            onOff(ModConfigs.isSafeTeleport())))
                    .append(Component.literal(" "));
            menu.append(createI18nButton("menu.tpatools.config.button.allowteleportrideentity_overview",
                            "menu.tpatools.config.hover.allowteleportrideentity",
                            "/tpatools configs allowteleportrideentity", ChatFormatting.WHITE, true,
                            onOff(ModConfigs.isAllowTeleportRideEntity())))
                    .append(Component.literal("\n"));

            menu.append(sectionTitle("menu.tpatools.config.category.home", "Homes"));
            menu.append(createI18nButton("menu.tpatools.config.button.setmaxhome_overview",
                            "menu.tpatools.config.hover.setmaxhome",
                            "/tpatools configs setmaxhome", ChatFormatting.WHITE, true,
                            ModConfigs.getMaxHomes()))
                    .append(Component.literal(" "));
            menu.append(createI18nButton("menu.tpatools.config.button.homeinvitecdtime_overview",
                            "menu.tpatools.config.hover.homeinvitecdtime",
                            "/tpatools configs homeinvitecdtime", ChatFormatting.WHITE, true,
                            ModConfigs.getHomeInviteCooldown()))
                    .append(Component.literal(" "));
            menu.append(createI18nButton("menu.tpatools.config.button.homeinviteovertime_overview",
                            "menu.tpatools.config.hover.homeinviteovertime",
                            "/tpatools configs homeinviteovertime", ChatFormatting.WHITE, true,
                            ModConfigs.getHomeInviteTimeout()))
                    .append(Component.literal("\n"));

            menu.append(sectionTitle("menu.tpatools.config.category.warp", "Warps"));
            menu.append(createI18nButton("menu.tpatools.config.button.setmaxwarpcount_overview",
                            "menu.tpatools.config.hover.setmaxwarpcount",
                            "/tpatools configs setmaxwarpcount", ChatFormatting.WHITE, true,
                            ModConfigs.getMaxWarpCount()))
                    .append(Component.literal("\n"));

            menu.append(sectionTitle("menu.tpatools.config.category.rtp", "Random Teleport"));
            menu.append(createI18nButton("menu.tpatools.config.button.rtpscope_overview",
                            "menu.tpatools.config.hover.rtpscope",
                            "/tpatools configs rtpscope", ChatFormatting.WHITE, true,
                            ModConfigs.getRtpScope()))
                    .append(Component.literal(" "));
            menu.append(createI18nButton("menu.tpatools.config.button.rtpcdtime_overview",
                            "menu.tpatools.config.hover.rtpcdtime",
                            "/tpatools configs rtpcdtime", ChatFormatting.WHITE, true,
                            ModConfigs.getRtpCooldownTime()))
                    .append(Component.literal("\n"));

            menu.append(Component.literal("=============================\n")
                    .withStyle(ChatFormatting.GOLD));
            menu.append(createI18nButton("menu.tpatools.config.button.backsettings",
                            "menu.tpatools.config.hover.backsettings",
                            "/tpatools", ChatFormatting.GRAY, true))
                    .append(Component.literal("\n"));

            player.sendSystemMessage(menu);
        }

        public static void showMenuStyleMenu(ServerPlayer player) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openMenuStyleMenu(player);
                return;
            }
            MutableComponent menu = Component.literal("");
            menu.append(Component.literal("====== TPATools - setting/menustyle ======\n")
                            .withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.tips.menustyle",
                            "Choose whether TPATools menus are displayed in chat or as chest GUIs.\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.default.menustyle",
                            "- Default: chat (currently: %s)", ModConfigs.getMenuStyle())
                            .withStyle(ChatFormatting.GRAY))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.menustyle_chat",
                            "menu.tpatools.config.hover.menustyle",
                            "/tpatools configs menustyle chat",
                            "chat".equals(ModConfigs.getMenuStyle()) ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.menustyle_chest",
                            "menu.tpatools.config.hover.menustyle",
                            "/tpatools configs menustyle chest",
                            "chest".equals(ModConfigs.getMenuStyle()) ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal("\n=============================\n").withStyle(ChatFormatting.GOLD));
            player.sendSystemMessage(menu);
        }

        public static void showFakePlayerPermissionMenu(ServerPlayer player) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openFakePlayerPermissionMenu(player);
                return;
            }
            MutableComponent menu = Component.literal("");
            menu.append(Component.literal("====== TPATools - setting/fakeplayerpermission ======\n")
                            .withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.tips.fakeplayerpermission",
                            "Controls who may teleport Carpet fake players (via /tpa, /tpahere and /home invite).\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.default.fakeplayerpermission",
                            "- Default: all (currently: %s)", ModConfigs.getFakePlayerPermission())
                            .withStyle(ChatFormatting.GRAY))
                    .append(Component.literal("\n"));

            String[] modes = {"all", "ops", "whitelist"};
            for (String mode : modes) {
                boolean current = mode.equals(ModConfigs.getFakePlayerPermission());
                menu.append(createI18nButton("menu.tpatools.config.button.fakeplayerpermission_" + mode,
                                "menu.tpatools.config.hover.fakeplayerpermission",
                                "/tpatools configs fakeplayerpermission " + mode,
                                current ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                                true))
                        .append(Component.literal(" "));
            }
            menu.append(Component.literal("\n"))
                    .append(createI18nButton("menu.tpatools.config.button.fakeplayerwhitelist_menu",
                            "menu.tpatools.config.hover.fakeplayerwhitelist",
                            "/tpatools configs fakeplayerwhitelist",
                            ChatFormatting.AQUA,
                            true))
                    .append(Component.literal("\n=============================\n")
                            .withStyle(ChatFormatting.GOLD));
            player.sendSystemMessage(menu);
        }

        public static void showFakePlayerWhitelistMenu(ServerPlayer player) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openFakePlayerWhitelistMenu(player, 0);
                return;
            }
            List<ModConfigs.WhitelistEntry> entries = ModConfigs.getFakePlayerWhitelist();
            MutableComponent menu = Component.literal("");
            menu.append(Component.literal("====== TPATools - setting/fakeplayerwhitelist ======\n")
                            .withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.tips.fakeplayerwhitelist",
                            "Players in this whitelist can teleport Carpet fake players when fakeplayerpermission is whitelist.\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.default.fakeplayerwhitelist",
                            "- Current whitelist entries: %s", entries.size())
                            .withStyle(ChatFormatting.GRAY))
                    .append(Component.literal("\n"));

            if (entries.isEmpty()) {
                menu.append(ModUtils.translateWithFallback("menu.tpatools.config.whitelist.empty",
                                "The fake player whitelist is empty.")
                        .withStyle(ChatFormatting.GRAY))
                        .append(Component.literal("\n"));
            } else {
                for (ModConfigs.WhitelistEntry entry : entries) {
                    String name = entry.name != null ? entry.name : String.valueOf(entry.uuid);
                    menu.append(Component.literal("- " + name + " ").withStyle(ChatFormatting.WHITE))
                            .append(createI18nButton("menu.tpatools.chest.button.whitelist_remove",
                                    "menu.tpatools.chest.hover.whitelist_remove",
                                    "/tpatools configs fakeplayerwhitelist remove " + name,
                                    ChatFormatting.RED,
                                    true))
                            .append(Component.literal("\n"));
                }
            }

            menu.append(ModUtils.translateWithFallback("menu.tpatools.config.whitelist.add_candidates",
                            "- Add online players:")
                    .withStyle(ChatFormatting.WHITE))
                    .append(Component.literal(" "));
            int candidates = 0;
            for (ServerPlayer online : player.level().getServer().getPlayerList().getPlayers()) {
                String name = online.getName().getString();
                boolean inList = false;
                for (ModConfigs.WhitelistEntry entry : entries) {
                    if ((entry.name != null && entry.name.equalsIgnoreCase(name))
                            || (entry.uuid != null && entry.uuid.equalsIgnoreCase(online.getUUID().toString()))) {
                        inList = true;
                        break;
                    }
                }
                if (inList) {
                    continue;
                }
                menu.append(createI18nButton("menu.tpatools.chest.button.whitelist_add_player",
                                "menu.tpatools.chest.hover.whitelist_add",
                                "/tpatools configs fakeplayerwhitelist add " + name,
                                ChatFormatting.GREEN,
                                true,
                                name))
                        .append(Component.literal(" "));
                candidates++;
            }
            if (candidates == 0) {
                menu.append(ModUtils.translateWithFallback("menu.tpatools.config.whitelist.no_candidates",
                                "No online players available to add.")
                        .withStyle(ChatFormatting.GRAY));
            }
            menu.append(Component.literal("\n=============================\n")
                    .withStyle(ChatFormatting.GOLD));
            player.sendSystemMessage(menu);
        }

        public static void showEnableCommandsMenu(ServerPlayer player) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openEnableCommandsMenu(player);
                return;
            }
            MutableComponent menu = Component.literal("");
            menu.append(Component.literal("====== TPATools - setting/enable ======\n")
                            .withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.tips.enable",
                            "Click a command to toggle it on or off. The setting is saved in config.json. Shortcut commands follow their group.\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.default.enable",
                            "- Default: all enabled (currently: tpa:%s home:%s grave:%s back:%s warp:%s rtp:%s)",
                            onOff(ModConfigs.isCommandEnabled("tpa")),
                            onOff(ModConfigs.isCommandEnabled("home")),
                            onOff(ModConfigs.isCommandEnabled("grave")),
                            onOff(ModConfigs.isCommandEnabled("back")),
                            onOff(ModConfigs.isCommandEnabled("warp")),
                            onOff(ModConfigs.isCommandEnabled("rtp")))
                            .withStyle(ChatFormatting.GRAY))
                    .append(Component.literal("\n"));

            for (String command : ModConfigs.TOGGLEABLE_COMMANDS) {
                boolean enabled = ModConfigs.isCommandEnabled(command);
                menu.append(createI18nButton("menu.tpatools.config.button.enable_cmd",
                                "menu.tpatools.config.hover.enable_cmd",
                                "/tpatools configs enable " + command + " " + (!enabled),
                                enabled ? ChatFormatting.GREEN : ChatFormatting.RED,
                                true,
                                command, onOff(enabled)))
                        .append(Component.literal(" "));
            }
            menu.append(Component.literal("\n=============================\n")
                    .withStyle(ChatFormatting.GOLD));
            player.sendSystemMessage(menu);
        }

        public static void showSetLanguageMenu(ServerPlayer player) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openSetLanguageMenu(player);
                return;
            }
            MutableComponent menu = Component.literal("");

            // 标题
            menu.append(Component.literal("====== TPATools - setting/setlanguage ======\n")
                            .withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.tips.setlanguage", "This setting is used to modify the hot-reload language feature of the TPATools mod.\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.default.setlanguage", "- Default value: zh_cn (currently {})", ModConfigs.getDefaultLanguage())
                            .withStyle(ChatFormatting.GRAY));

            // 按钮
            menu.append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.setlanguage_1",
                            "menu.tpatools.config.hover.setlanguage",
                            "/tpatools configs setlanguage zh_cn",
                            "zh_cn".equals(ModConfigs.getDefaultLanguage()) ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.setlanguage_2",
                            "menu.tpatools.config.hover.setlanguage",
                            "/tpatools configs setlanguage en_us",
                            "en_us".equals(ModConfigs.getDefaultLanguage()) ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.setlanguage_3",
                            "menu.tpatools.config.hover.setlanguage",
                            "/tpatools configs setlanguage fr_fr",
                            "fr_fr".equals(ModConfigs.getDefaultLanguage()) ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.setlanguage_4",
                            "menu.tpatools.config.hover.setlanguage",
                            "/tpatools configs setlanguage es_es",
                            "es_es".equals(ModConfigs.getDefaultLanguage()) ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.setlanguage_5",
                            "menu.tpatools.config.hover.setlanguage",
                            "/tpatools configs setlanguage pt_br",
                            "pt_br".equals(ModConfigs.getDefaultLanguage()) ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.setlanguage_6",
                            "menu.tpatools.config.hover.setlanguage",
                            "/tpatools configs setlanguage zh_cn_cute",
                            "zh_cn_cute".equals(ModConfigs.getDefaultLanguage()) ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true));

            // 分割线
            menu.append(Component.literal("\n=============================\n")
                    .withStyle(ChatFormatting.GOLD));

            player.sendSystemMessage(menu);
        }

        public static void showSetMaxHomeMenu(ServerPlayer player) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openSetMaxHomeMenu(player);
                return;
            }
            MutableComponent menu = Component.literal("");

            // 标题
            menu.append(Component.literal("====== TPATools - setting/setmaxhome ======\n")
                            .withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.tips.setmaxhome", "This setting controls the maximum number of homes allowed for all players on the server.\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.default.setmaxhome", "- Default: 2 (currently: {})", ModConfigs.getMaxHomes())
                            .withStyle(ChatFormatting.GRAY));

            // 按钮
            menu.append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.setmaxhome_2",
                            "menu.tpatools.config.hover.setmaxhome",
                            "/tpatools configs setmaxhome 2",
                            2 == ModConfigs.getMaxHomes() ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.setmaxhome_3",
                            "menu.tpatools.config.hover.setmaxhome",
                            "/tpatools configs setmaxhome 3",
                            3 == ModConfigs.getMaxHomes() ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.setmaxhome_5",
                            "menu.tpatools.config.hover.setmaxhome",
                            "/tpatools configs setmaxhome 5",
                            5 == ModConfigs.getMaxHomes() ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.setmaxhome",
                            "menu.tpatools.config.hover.setmaxhome",
                            "/tpatools configs setmaxhome ",
                            ChatFormatting.GRAY,
                            false));

            // 分割线
            menu.append(Component.literal("\n=============================\n")
                    .withStyle(ChatFormatting.GOLD));

            player.sendSystemMessage(menu);
        }

        public static void showNeedOpMenu(ServerPlayer player) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openNeedOpMenu(player);
                return;
            }
            MutableComponent menu = Component.literal("");

            // 标题
            menu.append(Component.literal("====== TPATools - setting/needop ======\n")
                            .withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.tips.needop", "Used to specify whether certain commands require OP permission.\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.default.needop", "- Default: tpa:false home:false grave:false back:false\n (currently set to tpa:{}, home:{}, grave:{}, back:{})",
                                    ModConfigs.commandPermissions.getOrDefault("tpa", false),
                                    ModConfigs.commandPermissions.getOrDefault("home", false),
                                    ModConfigs.commandPermissions.getOrDefault("grave", false),
                                    ModConfigs.commandPermissions.getOrDefault("back", false))
                            .withStyle(ChatFormatting.GRAY));

            // 按钮
            menu.append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.needop_tpa",
                            "menu.tpatools.config.hover.needop_tpa",
                            "/tpatools configs needop tpa " + (!ModConfigs.commandPermissions.getOrDefault("tpa", false)),
                            ModConfigs.commandPermissions.getOrDefault("tpa", false) ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.needop_home",
                            "menu.tpatools.config.hover.needop_home",
                            "/tpatools configs needop home " + (!ModConfigs.commandPermissions.getOrDefault("home", false)),
                            ModConfigs.commandPermissions.getOrDefault("home", false) ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.needop_grave",
                            "menu.tpatools.config.hover.needop_grave",
                            "/tpatools configs needop grave " + (!ModConfigs.commandPermissions.getOrDefault("grave", false)),
                            ModConfigs.commandPermissions.getOrDefault("grave", false) ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.needop_back",
                            "menu.tpatools.config.hover.needop_back",
                            "/tpatools configs needop back " + (!ModConfigs.commandPermissions.getOrDefault("back", false)),
                            ModConfigs.commandPermissions.getOrDefault("back", false) ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.needop_warp",
                            "menu.tpatools.config.hover.needop_warp",
                            "/tpatools configs needop warp " + (!ModConfigs.commandPermissions.getOrDefault("warp", false)),
                            ModConfigs.commandPermissions.getOrDefault("warp", false) ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.needop_rtp",
                            "menu.tpatools.config.hover.needop_rtp",
                            "/tpatools configs needop rtp " + (!ModConfigs.commandPermissions.getOrDefault("rtp", false)),
                            ModConfigs.commandPermissions.getOrDefault("rtp", false) ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true));

            // 分割线
            menu.append(Component.literal("\n=============================\n")
                    .withStyle(ChatFormatting.GOLD));

            player.sendSystemMessage(menu);
        }

        public static void showTPAWaitTimeMenu(ServerPlayer player) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openTPAWaitTimeMenu(player);
                return;
            }
            MutableComponent menu = Component.literal("");

            // 标题
            menu.append(Component.literal("====== TPATools - setting/tpawaittime ======\n")
                            .withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.tips.tpawaittime", "Sets the timeout duration for TPA requests.\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.default.tpawaittime", "- Default: 30 (unit: seconds) (currently set to {} seconds)", ModConfigs.getWaitSeconds())
                            .withStyle(ChatFormatting.GRAY));

            // 按钮
            menu.append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.tpawaittime_30",
                            "menu.tpatools.config.hover.tpawaittime",
                            "/tpatools configs tpawaittime 30",
                            30 == ModConfigs.getWaitSeconds() ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.tpawaittime_60",
                            "menu.tpatools.config.hover.tpawaittime",
                            "/tpatools configs tpawaittime 60",
                            60 == ModConfigs.getWaitSeconds() ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.tpawaittime",
                            "menu.tpatools.config.hover.tpawaittime",
                            "/tpatools configs tpawaittime ",
                            ChatFormatting.GRAY,
                            false));

            // 分割线
            menu.append(Component.literal("\n=============================\n")
                    .withStyle(ChatFormatting.GOLD));

            player.sendSystemMessage(menu);
        }

        public static void showTPACDTimeMenu(ServerPlayer player) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openTPACDTimeMenu(player);
                return;
            }
            MutableComponent menu = Component.literal("");

            // 标题
            menu.append(Component.literal("====== TPATools - setting/tpacdtime ======\n")
                            .withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.tips.tpacdtime", "Sets the cooldown duration between TPA requests.\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.default.tpacdtime", "- Default: 0 (unit: seconds) (currently set to {} seconds)", (ModConfigs.getCooldownTime() / 1000)))
                    .withStyle(ChatFormatting.GRAY);

            // 按钮
            menu.append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.tpacdtime_0",
                            "menu.tpatools.config.hover.tpacdtime",
                            "/tpatools configs tpacdtime 0",
                            0 == (ModConfigs.getCooldownTime() / 1000) ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.tpacdtime_10",
                            "menu.tpatools.config.hover.tpacdtime",
                            "/tpatools configs tpacdtime 10",
                            10 == (ModConfigs.getCooldownTime() / 1000) ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.tpacdtime_30",
                            "menu.tpatools.config.hover.tpacdtime",
                            "/tpatools configs tpacdtime 30",
                            30 == (ModConfigs.getCooldownTime() / 1000) ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.tpacdtime",
                            "menu.tpatools.config.hover.tpacdtime",
                            "/tpatools configs tpacdtime ",
                            ChatFormatting.GRAY,
                            false));

            // 分割线
            menu.append(Component.literal("\n=============================\n")
                    .withStyle(ChatFormatting.GOLD));

            player.sendSystemMessage(menu);
        }

        public static void showDebugMenu(ServerPlayer player) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openDebugMenu(player);
                return;
            }
            MutableComponent menu = Component.literal("");

            // 标题
            menu.append(Component.literal("====== TPATools - setting/debug ======\n")
                            .withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.tips.debug", "Used to enable debug mode.\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.tips.debug_2", "Important note: This mode only toggles logging for this mod on the server. If you are an administrator but cannot view logs, please enable this cautiously.\n")
                            .withStyle(ChatFormatting.RED))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.default.debug", "- Default: false (currently set to {})", ModConfigs.isDebugEnabled()))
                    .withStyle(ChatFormatting.GRAY);

            // 按钮
            boolean debugEnabled = ModConfigs.isDebugEnabled();
            menu.append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.debugvalue.false",
                            "menu.tpatools.config.hover.debugvalue.false",
                            "/tpatools debug false",
                            !debugEnabled ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.debugvalue.true",
                            "menu.tpatools.config.hover.debugvalue.true",
                            "/tpatools debug true",
                            debugEnabled ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true));

            // 分割线
            menu.append(Component.literal("\n=============================\n")
                    .withStyle(ChatFormatting.GOLD));

            player.sendSystemMessage(menu);
        }

        public static void showAllowTeleportRideEntityMenu(ServerPlayer player) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openAllowTeleportRideEntityMenu(player);
                return;
            }
            MutableComponent menu = Component.literal("");
            menu.append(Component.literal("====== TPATools - setting/allowteleportrideentity ======\n")
                    .withStyle(ChatFormatting.GOLD));
            // 骑乘实体传送设置
            boolean allowRideTeleport = ModConfigs.isAllowTeleportRideEntity();
            ChatFormatting rideColor = allowRideTeleport ? ChatFormatting.GREEN : ChatFormatting.RED;
            menu.append(ModUtils.translateWithFallback("menu.tpatools.config.tips.allowteleportrideentity",
                                    "This setting controls whether to teleport ridden entities with players when using /tpa.\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.default.allowteleportrideentity",
                                    "- Default: false (currently set to %s)", allowRideTeleport)
                            .withStyle(ChatFormatting.GRAY))
                    .append(createI18nButton(allowRideTeleport ? "menu.tpatools.config.button.allowteleportrideentity_true" : "menu.tpatools.config.button.allowteleportrideentity_false",
                            "menu.tpatools.config.hover.allowteleportrideentity",
                            "/tpatools configs allowteleportrideentity " + (!allowRideTeleport),
                            rideColor,
                            true));

            menu.append(Component.literal("\n=============================\n")
                    .withStyle(ChatFormatting.GOLD));

            player.sendSystemMessage(menu);
        }

        public static void showSafeTeleportMenu(ServerPlayer player) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openSafeTeleportMenu(player);
                return;
            }
            MutableComponent menu = Component.literal("");
            menu.append(Component.literal("====== TPATools - setting/safeteleport ======\n")
                    .withStyle(ChatFormatting.GOLD));
            boolean safeTeleport = ModConfigs.isSafeTeleport();
            ChatFormatting safeColor = safeTeleport ? ChatFormatting.GREEN : ChatFormatting.RED;
            menu.append(ModUtils.translateWithFallback("menu.tpatools.config.tips.safeteleport",
                                    "This setting controls whether to check for safe teleport positions when using /home, /grave, /back.\nIf the destination is blocked, the player will be teleported to a nearby safe location.\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.default.safeteleport",
                                    "- Default: true (currently set to %s)", safeTeleport)
                            .withStyle(ChatFormatting.GRAY))
                    .append(createI18nButton(safeTeleport ? "menu.tpatools.config.button.safeteleport_true" : "menu.tpatools.config.button.safeteleport_false",
                            "menu.tpatools.config.hover.safeteleport",
                            "/tpatools configs safeteleport " + (!safeTeleport),
                            safeColor,
                            true));

            menu.append(Component.literal("\n=============================\n")
                    .withStyle(ChatFormatting.GOLD));

            player.sendSystemMessage(menu);
        }

        public static void showAboutMenu(ServerPlayer player) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openAboutMenu(player);
                return;
            }
            MutableComponent menu = Component.literal("");
            menu.append(Component.literal("====== TPATools - about ======\n")
                            .withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback("menu.tpatools.about.main", "Thanx for using TPATools. Your translation maybe not complete.\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(ModUtils.translateWithFallback("menu.tpatools.about.url.mcmod", "[MCMod Wiki Page]")
                            .withStyle(style -> style.withClickEvent(new ClickEvent.OpenUrl(URI.create("https://www.mcmod.cn/class/22216.html")))
                                    .withHoverEvent(new HoverEvent.ShowText(ModUtils.translateWithFallback("menu.tpatools.about.hover.url.mcmod", "Click to open the MCMod Wiki Page.Only for Chinese players.")))
                            )
                            .withStyle(ChatFormatting.AQUA))
                    .append(Component.literal(" "))
                    .append(ModUtils.translateWithFallback("menu.tpatools.about.url.modrinth", "[Modrinth Page]")
                            .withStyle(style -> style.withClickEvent(new ClickEvent.OpenUrl(URI.create("https://modrinth.com/mod/tpatools")))
                                    .withHoverEvent(new HoverEvent.ShowText(ModUtils.translateWithFallback("menu.tpatools.about.hover.url.modrinth", "Click to open the Modrinth Page.")))
                            )
                            .withStyle(ChatFormatting.GREEN))
                    .append(Component.literal(" "))
                    .append(ModUtils.translateWithFallback("menu.tpatools.about.url.github", "[GitHub issue Page]")
                            .withStyle(style -> style.withClickEvent(new ClickEvent.OpenUrl(URI.create("https://github.com/kicobicn/TPATools/issues")))
                                    .withHoverEvent(new HoverEvent.ShowText(ModUtils.translateWithFallback("menu.tpatools.about.hover.url.github", "Click to open the GitHub issue Page.")))
                            )
                            .withStyle(ChatFormatting.DARK_GRAY)
                    );

            menu.append(Component.literal("\n===================")
                    .withStyle(ChatFormatting.GOLD));

            player.sendSystemMessage(menu);
        }

        public static void showHomeInviteCDTimeMenu(ServerPlayer player) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openHomeInviteCDTimeMenu(player);
                return;
            }
            MutableComponent menu = Component.literal("");

            // 标题
            menu.append(Component.literal("====== TPATools - setting/homeinvitecdtime ======\n")
                            .withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.tips.homeinvitecdtime", "Sets the cooldown duration between home invite requests.\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.default.homeinvitecdtime", "- Default: 0 (unit: seconds) (currently set to {} seconds)", ModConfigs.getHomeInviteCooldown())
                            .withStyle(ChatFormatting.GRAY));

            // 按钮
            int homeInviteCDTime = ModConfigs.getHomeInviteCooldown();
            menu.append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.homeinvitecdtime_0",
                            "menu.tpatools.config.hover.homeinvitecdtime",
                            "/tpatools configs homeinvitecdtime 0",
                            0 == homeInviteCDTime ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.homeinvitecdtime_10",
                            "menu.tpatools.config.hover.homeinvitecdtime",
                            "/tpatools configs homeinvitecdtime 10",
                            10 == homeInviteCDTime ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.homeinvitecdtime_30",
                            "menu.tpatools.config.hover.homeinvitecdtime",
                            "/tpatools configs homeinvitecdtime 30",
                            30 == homeInviteCDTime ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.homeinvitecdtime",
                            "menu.tpatools.config.hover.homeinvitecdtime",
                            "/tpatools configs homeinvitecdtime ",
                            ChatFormatting.GRAY,
                            false));

            // 分割线
            menu.append(Component.literal("\n=============================\n")
                    .withStyle(ChatFormatting.GOLD));

            player.sendSystemMessage(menu);
        }

        public static void showHomeInviteOverTimeMenu(ServerPlayer player) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openHomeInviteOverTimeMenu(player);
                return;
            }
            MutableComponent menu = Component.literal("");

            // 标题
            menu.append(Component.literal("====== TPATools - setting/homeinviteovertime ======\n")
                            .withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.tips.homeinviteovertime", "Sets the timeout duration for home invite requests.\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.default.homeinviteovertime", "- Default: 30 (unit: seconds) (currently set to {} seconds)", ModConfigs.getHomeInviteTimeout())
                            .withStyle(ChatFormatting.GRAY));

            // 按钮
            int homeInviteOverTime = ModConfigs.getHomeInviteTimeout();
            menu.append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.homeinviteovertime_30",
                            "menu.tpatools.config.hover.homeinviteovertime",
                            "/tpatools configs homeinviteovertime 30",
                            30 == homeInviteOverTime ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.homeinviteovertime_60",
                            "menu.tpatools.config.hover.homeinviteovertime",
                            "/tpatools configs homeinviteovertime 60",
                            60 == homeInviteOverTime ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.homeinviteovertime_120",
                            "menu.tpatools.config.hover.homeinviteovertime",
                            "/tpatools configs homeinviteovertime 120",
                            120 == homeInviteOverTime ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.homeinviteovertime",
                            "menu.tpatools.config.hover.homeinviteovertime",
                            "/tpatools configs homeinviteovertime ",
                            ChatFormatting.GRAY,
                            false));

            // 分割线
            menu.append(Component.literal("\n=============================\n")
                    .withStyle(ChatFormatting.GOLD));

            player.sendSystemMessage(menu);
        }

        public static void showRTPScopeMenu(ServerPlayer player) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openRTPScopeMenu(player);
                return;
            }
            MutableComponent menu = Component.literal("");

            // 标题
            menu.append(Component.literal("====== TPATools - setting/rtpscope ======\n")
                            .withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.tips.rtpscope", "Sets the radius for random teleportation.\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.default.rtpscope", "- Default: 100000 (unit: blocks) (currently set to %d blocks)", ModConfigs.getRtpScope())
                            .withStyle(ChatFormatting.GRAY));

            // 按钮
            int rtpScope = ModConfigs.getRtpScope();
            menu.append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.rtpscope_10000",
                            "menu.tpatools.config.hover.rtpscope",
                            "/tpatools configs rtpscope 10000",
                            10000 == rtpScope ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.rtpscope_20000",
                            "menu.tpatools.config.hover.rtpscope",
                            "/tpatools configs rtpscope 20000",
                            20000 == rtpScope ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.rtpscope_50000",
                            "menu.tpatools.config.hover.rtpscope",
                            "/tpatools configs rtpscope 50000",
                            50000 == rtpScope ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.rtpscope_100000",
                            "menu.tpatools.config.hover.rtpscope",
                            "/tpatools configs rtpscope 100000",
                            100000 == rtpScope ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.rtpscope_custom",
                            "menu.tpatools.config.hover.rtpscope",
                            "/tpatools configs rtpscope ",
                            ChatFormatting.GRAY,
                            false));

            // 分割线
            menu.append(Component.literal("\n=============================\n")
                    .withStyle(ChatFormatting.GOLD));

            player.sendSystemMessage(menu);
        }

        public static void showRTPCooldownTimeMenu(ServerPlayer player) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openRTPCooldownTimeMenu(player);
                return;
            }
            MutableComponent menu = Component.literal("");

            // 标题
            menu.append(Component.literal("====== TPATools - setting/rtpcooldown ======\n")
                            .withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.tips.rtpcdtime", "Sets the cooldown time for random teleportation.\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.default.rtpcdtime", "- Default: 30 (unit: seconds) (currently set to {} seconds)", ModConfigs.getRtpCooldownTime())
                            .withStyle(ChatFormatting.GRAY));

            // 按钮
            int rtpcoolDown = ModConfigs.getRtpCooldownTime();
            menu.append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.rtpcdtime_30",
                            "menu.tpatools.config.hover.rtpcdtime",
                            "/tpatools configs rtpcdtime 30",
                            30 == rtpcoolDown ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.rtpcdtime_60",
                            "menu.tpatools.config.hover.rtpcdtime",
                            "/tpatools configs rtpcdtime 60",
                            60 == rtpcoolDown ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.rtpcdtime_120",
                            "menu.tpatools.config.hover.rtpcdtime",
                            "/tpatools configs rtpcdtime 120",
                            120 == rtpcoolDown ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.rtpcdtime_custom",
                            "menu.tpatools.config.hover.rtpcdtime",
                            "/tpatools configs rtpcdtime ",
                            ChatFormatting.GRAY,
                            false));

            // 分割线
            menu.append(Component.literal("\n=============================\n")
                    .withStyle(ChatFormatting.GOLD));

            player.sendSystemMessage(menu);
        }

        public static void showMaxWarpCountMenu(ServerPlayer player) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openMaxWarpCountMenu(player);
                return;
            }
            MutableComponent menu = Component.literal("");

            // 标题
            menu.append(Component.literal("====== TPATools - setting/maxwarpcount ======\n")
                            .withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.tips.setmaxwarpcount", "Sets the maximum number of warps.\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.default.setmaxwarpcount", "- Default: 3 (currently set to {} warps)", ModConfigs.getMaxWarpCount())
                            .withStyle(ChatFormatting.GRAY));

            // 按钮
            int maxWarpCount = ModConfigs.getMaxWarpCount();
            menu.append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.setmaxwarpcount_1",
                            "menu.tpatools.config.hover.setmaxwarpcount",
                            "/tpatools configs setmaxwarpcount 1",
                            1 == maxWarpCount ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.setmaxwarpcount_2",
                            "menu.tpatools.config.hover.setmaxwarpcount",
                            "/tpatools configs setmaxwarpcount 2",
                            2 == maxWarpCount ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.setmaxwarpcount_3",
                            "menu.tpatools.config.hover.setmaxwarpcount",
                            "/tpatools configs setmaxwarpcount 3",
                            3 == maxWarpCount ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.setmaxwarpcount_4",
                            "menu.tpatools.config.hover.setmaxwarpcount",
                            "/tpatools configs setmaxwarpcount 4",
                            4 == maxWarpCount ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.setmaxwarpcount_5",
                            "menu.tpatools.config.hover.setmaxwarpcount",
                            "/tpatools configs setmaxwarpcount 5",
                            5 == maxWarpCount ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.setmaxwarpcount_custom",
                            "menu.tpatools.config.hover.setmaxwarpcount",
                            "/tpatools configs setmaxwarpcount ",
                            ChatFormatting.GRAY,
                            false));

            // 分割线
            menu.append(Component.literal("\n=============================\n")
                    .withStyle(ChatFormatting.GOLD));

            player.sendSystemMessage(menu);
        }

        public static void showTeleportNeedTimeMenu(ServerPlayer player) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openTeleportNeedTimeMenu(player);
                return;
            }
            MutableComponent menu = Component.literal("");

            boolean teleportNeedTime = ModConfigs.isTeleportNeedTime();
            ChatFormatting teleportNeedTimeColor = teleportNeedTime ? ChatFormatting.GREEN : ChatFormatting.RED;
            menu.append(ModUtils.translateWithFallback("menu.tpatools.config.tips.teleportneedtime",
                                    "This setting controls whether to teleport ridden entities with players when using /tpa.\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.default.teleportneedtime",
                                    "- Default: false (currently set to %s)", teleportNeedTime)
                            .withStyle(ChatFormatting.GRAY))
                    .append(createI18nButton(teleportNeedTime ? "menu.tpatools.config.button.teleportneedtime_true" : "menu.tpatools.config.button.teleportneedtime_false",
                            "menu.tpatools.config.hover.teleportneedtime",
                            "/tpatools configs teleportneedtime " + (!teleportNeedTime),
                            teleportNeedTimeColor,
                            true));

            menu.append(Component.literal("\n=============================\n")
                    .withStyle(ChatFormatting.GOLD));

            player.sendSystemMessage(menu);
        }

        public static void showTeleportDelayTimeMenu(ServerPlayer player) {
            if (ModConfigs.isChestMenuStyle()) {
                ChestMenus.openTeleportDelayTimeMenu(player);
                return;
            }
            MutableComponent menu = Component.literal("");

            int teleportDelayTime = ModConfigs.getTeleportDelayTime();
            menu.append(Component.literal("====== TPATools - setting/teleportdelaytime ======\n")
                            .withStyle(ChatFormatting.GOLD))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.tips.teleportdelaytime",
                                    "This setting controls how many seconds players must stand still before the teleport happens.\n")
                            .withStyle(ChatFormatting.WHITE))
                    .append(ModUtils.translateWithFallback("menu.tpatools.config.default.teleportdelaytime",
                                    "- Default: 3 (unit: seconds) (currently set to %d seconds)", teleportDelayTime)
                            .withStyle(ChatFormatting.GRAY));

            menu.append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.teleportdelaytime_3",
                            "menu.tpatools.config.hover.teleportdelaytime",
                            "/tpatools configs teleportdelaytime 3",
                            3 == teleportDelayTime ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.teleportdelaytime_5",
                            "menu.tpatools.config.hover.teleportdelaytime",
                            "/tpatools configs teleportdelaytime 5",
                            5 == teleportDelayTime ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.config.button.teleportdelaytime_custom",
                            "menu.tpatools.config.hover.teleportdelaytime",
                            "/tpatools configs teleportdelaytime ",
                            ChatFormatting.AQUA,
                            false));

            menu.append(Component.literal("\n=============================\n")
                    .withStyle(ChatFormatting.GOLD));

            player.sendSystemMessage(menu);
        }
    }

    public static void showWarpMenu(ServerPlayer player) {
        if (ModConfigs.isChestMenuStyle()) {
            ChestMenus.openWarpMenu(player);
            return;
        }
        MutableComponent menu = Component.literal("");
        // 标题
        menu.append(Component.literal("====== TPATools - warp ======\n")
                        .withStyle(ChatFormatting.GOLD))
                .append(ModUtils.translateWithFallback("menu.tpatools.warp.tip", "Warp point menu.\n")
                        .withStyle(ChatFormatting.WHITE));

        // 地标列表
        menu.append(Component.literal(" "))
                .append(createI18nButton("menu.tpatools.warp.button.warp_list",
                        "menu.tpatools.warp.hover.warp_list",
                        "/warp list",
                        ChatFormatting.GREEN,
                        true))
                .append(Component.literal(" "));
        if (CommandPermissionLevels.LEVEL_GAMEMASTERS.check(player.permissions())) {
            menu.append(Component.literal(" "))
                    .append(createI18nButton("menu.tpatools.warp.button.setwarp",
                            "menu.tpatools.warp.hover.setwarp",
                            "/warp set ",
                            ChatFormatting.GREEN,
                            false))
                    .append(Component.literal(" "));
        }

        // 分割线
        menu.append(Component.literal("\n=============================\n")
                        .withStyle(ChatFormatting.GOLD));

        player.sendSystemMessage(menu);
    }

    public static void showWarpList(ServerPlayer player, int page) {
        if (ModConfigs.isChestMenuStyle()) {
            ChestMenus.openWarpList(player, page);
            return;
        }
        if (WarpHandler.warpPoints.isEmpty()) {
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.warp.no_warps", "No warp points available."));
            return;
        }

        List<String> warpNames = new ArrayList<>(WarpHandler.warpPoints.keySet());
        int pageSize = 5;
        int totalPages = (int) Math.ceil((double) warpNames.size() / pageSize);
        page = Math.max(0, Math.min(page, totalPages - 1));

        MutableComponent menu = Component.literal("");

        // 标题
        menu.append(Component.literal("====== TPATools - Warp/list ======\n")
                        .withStyle(ChatFormatting.GOLD))
                .append(ModUtils.translateWithFallback("menu.tpatools.warp.title.warp_list", "        - Available Warp Points -\n")
                        .withStyle(ChatFormatting.WHITE))
                .append(Component.literal("\n"));

        // 显示当前页的warp点
        int startIndex = page * pageSize;
        int endIndex = Math.min(startIndex + pageSize, warpNames.size());

        for (int i = startIndex; i < endIndex; i++) {
            String warpName = warpNames.get(i);
            WarpHandler.WarpPoint warp = WarpHandler.warpPoints.get(warpName);

            menu.append(Component.literal("- " + warpName + "\n")
                    .withStyle(ChatFormatting.WHITE));

            String position = String.format("%s (x=%.2f, y=%.2f, z=%.2f)",
                    warp.dimension, warp.x, warp.y, warp.z);
            menu.append(Component.literal("  " + position + "\n")
                    .withStyle(ChatFormatting.GRAY));

            // 按钮行
            MutableComponent buttons = Component.literal("  ");
            buttons.append(createI18nButton("menu.tpatools.warp.button.teleport",
                            "menu.tpatools.warp.hover.teleport",
                            "/warp tp " + ModUtils.quoteCommandArgument(warpName),
                            ChatFormatting.GREEN,
                            true))
                    .append(Component.literal(" "));

            if (CommandPermissionLevels.LEVEL_GAMEMASTERS.check(player.permissions())) { // OP权限
                buttons.append(createI18nButton("menu.tpatools.warp.button.remove",
                                "menu.tpatools.warp.hover.remove",
                                "/warp remove " + ModUtils.quoteCommandArgument(warpName),
                                ChatFormatting.RED,
                                true))
                        .append(Component.literal(" "));
            }

            menu.append(buttons).append(Component.literal("\n"));
        }

        // 分页系统
        if (totalPages > 1) {
            menu.append(Component.literal("=============================\n")
                    .withStyle(ChatFormatting.GOLD));

            MutableComponent pagination = Component.literal(" ");
            pagination.append(createI18nButton("menu.tpatools.warp.button.previouspage",
                            "menu.tpatools.warp.hover.previouspage",
                            "/warp list page " + Math.max(0, page - 1),
                            ChatFormatting.GRAY,
                            true))
                    .append(Component.literal(" - " + (page + 1) + "/" + totalPages + " - "))
                    .append(createI18nButton("menu.tpatools.warp.button.nextpage",
                            "menu.tpatools.warp.hover.nextpage",
                            "/warp list page " + Math.min(totalPages - 1, page + 1),
                            ChatFormatting.GRAY,
                            true));

            menu.append(pagination).append(Component.literal("\n"));
        } else {
            menu.append(Component.literal("=============================\n")
                    .withStyle(ChatFormatting.GOLD));
        }

        player.sendSystemMessage(menu);
    }

    public static void showTPAPlayerMenu(ServerPlayer player, int page) {
        if (ModConfigs.isChestMenuStyle()) {
            ChestMenus.openTPAPlayerMenu(player, page);
            return;
        }
        showTPAPlayerMenuChat(player, page);
    }

    public static void showTPAPlayerMenuChat(ServerPlayer player, int page) {
        MinecraftServer server = player.level().getServer();
        List<ServerPlayer> targets = new ArrayList<>();
        for (ServerPlayer online : server.getPlayerList().getPlayers()) {
            if (!online.getUUID().equals(player.getUUID())) {
                targets.add(online);
            }
        }
        targets.sort(Comparator.comparing(p -> p.getName().getString(), String.CASE_INSENSITIVE_ORDER));

        MutableComponent menu = Component.literal("");
        menu.append(Component.literal("====== TPATools - tpa ======\n")
                        .withStyle(ChatFormatting.GOLD))
                .append(ModUtils.translateWithFallback("menu.tpatools.tpa.players_title",
                        "        - Online Players -\n")
                        .withStyle(ChatFormatting.WHITE))
                .append(ModUtils.translateWithFallback("menu.tpatools.tpa.player_tip",
                        "Click a player to send a teleport request.\n")
                        .withStyle(ChatFormatting.GRAY));

        if (targets.isEmpty()) {
            menu.append(ModUtils.translateWithFallback("menu.tpatools.tpa.no_players",
                            "No other players online.")
                    .withStyle(ChatFormatting.GRAY))
                    .append(Component.literal("\n"));
        } else {
            for (int i = 0; i < targets.size(); i++) {
                ServerPlayer target = targets.get(i);
                String name = target.getName().getString();
                menu.append(Component.literal("- ").withStyle(ChatFormatting.WHITE))
                        .append(Component.literal(name).withStyle(ChatFormatting.AQUA))
                        .append(Component.literal(" "))
                        .append(createButton(
                                ModUtils.translateWithFallback("menu.tpatools.tpa.button.tpa", "[TPA]"),
                                ModUtils.translateWithFallback("menu.tpatools.tpa.hover.button_tpa",
                                        "Request to teleport to %s", name),
                                "/tpa " + name,
                                ChatFormatting.GREEN,
                                true))
                        .append(Component.literal(" "))
                        .append(createButton(
                                ModUtils.translateWithFallback("menu.tpatools.tpa.button.tpahere", "[TPAHere]"),
                                ModUtils.translateWithFallback("menu.tpatools.tpa.hover.button_tpahere",
                                        "Ask %s to teleport to you", name),
                                "/tpahere " + name,
                                ChatFormatting.LIGHT_PURPLE,
                                true))
                        .append(Component.literal("\n"));
            }
        }

        menu.append(Component.literal(" "))
                .append(createI18nButton("menu.tpatools.tpa.button.requests",
                        "menu.tpatools.tpa.hover.requests",
                        "/tpar",
                        ChatFormatting.GOLD,
                        true))
                .append(Component.literal("\n"));

        menu.append(Component.literal("=============================\n")
                .withStyle(ChatFormatting.GOLD));
        player.sendSystemMessage(menu);
    }

    public static void showTPAMenu(ServerPlayer player) {
        showTPAMenu(player, 0);
    }

    public static void showTPAMenu(ServerPlayer player, int page) {
        if (ModConfigs.isChestMenuStyle()) {
            ChestMenus.openTPAMenu(player, page);
            return;
        }
        showTPAMenuChat(player, page);
    }

    public static void showTPAMenuChat(ServerPlayer player) {
        showTPAMenuChat(player, 0);
    }

    public static void showTPAMenuChat(ServerPlayer player, int page) {
        MutableComponent menu = Component.literal("");
        boolean receiving = TPAHandler.isTPAReceivingEnabled(player);
        menu.append(Component.literal("====== TPATools - tpa ======\n")
                        .withStyle(ChatFormatting.GOLD))
                .append(ModUtils.translateWithFallback("menu.tpatools.tpa.tip",
                        "Manage your TPA requests and receiving status.\n")
                        .withStyle(ChatFormatting.WHITE))
                .append(ModUtils.translateWithFallback("menu.tpatools.tpa.status",
                        "- Receiving TPA requests: %s",
                        ModUtils.translateWithFallback(
                                receiving ? "menu.tpatools.config.value.enabled" : "menu.tpatools.config.value.disabled",
                                receiving ? "Enabled" : "Disabled"))
                        .withStyle(ChatFormatting.GRAY))
                .append(Component.literal("\n"));

        menu.append(createI18nButton("menu.tpatools.tpa.button.toggle",
                        "menu.tpatools.tpa.hover.toggle",
                        "/tpatoggle",
                        receiving ? ChatFormatting.GREEN : ChatFormatting.RED,
                        true))
                .append(Component.literal("\n"));

        List<TPAHandler.TPARequest> pending = TPAHandler.requests.get(player.getUUID());
        List<TPAHandler.TPARequest> list = pending == null ? new ArrayList<>() : new ArrayList<>(pending);
        int pageSize = 8;
        int totalPages = Math.max(1, (list.size() + pageSize - 1) / pageSize);
        int current = Math.max(0, Math.min(page, totalPages - 1));
        if (list.isEmpty()) {
            menu.append(ModUtils.translateWithFallback("menu.tpatools.tpa.no_pending",
                            "No pending TPA requests.")
                    .withStyle(ChatFormatting.GRAY))
                    .append(Component.literal("\n"));
        } else {
            menu.append(ModUtils.translateWithFallback("menu.tpatools.tpa.pending",
                            "- Pending requests (%s):", list.size())
                    .withStyle(ChatFormatting.WHITE))
                    .append(Component.literal("\n"));
            int start = current * pageSize;
            int end = Math.min(start + pageSize, list.size());
            for (int i = start; i < end; i++) {
                TPAHandler.TPARequest request = list.get(i);
                String senderName = request.sender.getName().getString();
                menu.append(ModUtils.translateWithFallback(
                                request.isTPHere ? "menu.tpatools.tpa.request_tpahere" : "menu.tpatools.tpa.request_tpa",
                                request.isTPHere ? "%s wants you to teleport to them" : "%s wants to teleport to you",
                                senderName)
                        .withStyle(ChatFormatting.GRAY))
                        .append(Component.literal(" "))
                        .append(ModUtils.translateWithFallback("command.tpatools.tpa.accept", "Accept")
                                .withStyle(style -> style.withColor(ChatFormatting.GREEN)
                                        .withClickEvent(new ClickEvent.RunCommand("/tpaccept " + senderName))
                                        .withHoverEvent(new HoverEvent.ShowText(ModUtils.translateWithFallback(
                                                "menu.tpatools.tpa.hover.accept", "Accept this request")))))
                        .append(Component.literal(" "))
                        .append(ModUtils.translateWithFallback("command.tpatools.tpa.deny", "Deny")
                                .withStyle(style -> style.withColor(ChatFormatting.RED)
                                        .withClickEvent(new ClickEvent.RunCommand("/tpadeny " + senderName))
                                        .withHoverEvent(new HoverEvent.ShowText(ModUtils.translateWithFallback(
                                                "menu.tpatools.tpa.hover.deny", "Deny this request")))))
                        .append(Component.literal("\n"));
            }
            if (totalPages > 1) {
                MutableComponent pagination = Component.literal(" ");
                pagination.append(createI18nButton("menu.tpatools.home.button.previouspage",
                                "menu.tpatools.home.hover.previouspage",
                                "/tpar page " + Math.max(0, current - 1),
                                ChatFormatting.GRAY,
                                true))
                        .append(Component.literal(" - " + (current + 1) + "/" + totalPages + " - "))
                        .append(createI18nButton("menu.tpatools.home.button.nextpage",
                                "menu.tpatools.home.hover.nextpage",
                                "/tpar page " + Math.min(totalPages - 1, current + 1),
                                ChatFormatting.GRAY,
                                true));
                menu.append(pagination).append(Component.literal("\n"));
            }
        }
        menu.append(Component.literal("=============================\n")
                .withStyle(ChatFormatting.GOLD));
        player.sendSystemMessage(menu);
    }

    public static MutableComponent createButton(String text, String hoverText, String command, ChatFormatting color, boolean isClickable) {
        return createButton(Component.literal(text), Component.literal(hoverText), command, color, isClickable);
    }

    /** 用组件文本创建按钮：保留可翻译组件，客户端按自己的语言渲染 */
    public static MutableComponent createButton(Component text, Component hoverText, String command, ChatFormatting color, boolean isClickable) {
        return text.copy().withStyle(style -> {
            style = style.withColor(color);
            if (isClickable) {
                style = style.withClickEvent(new ClickEvent.RunCommand(command));
            } else {
                style = style.withClickEvent(new ClickEvent.SuggestCommand(command));
            }
            style = style.withHoverEvent(new HoverEvent.ShowText(hoverText));
            return style;
        });
    }

    public static MutableComponent createI18nButton(String translationKey, String hoverTranslationKey, String command, ChatFormatting color, boolean isClickable, Object... args) {
        MutableComponent textComponent = ModUtils.translateWithFallback(translationKey, translationKey, args);
        MutableComponent hoverComponent = ModUtils.translateWithFallback(hoverTranslationKey, hoverTranslationKey, args);
        return createButton(textComponent, hoverComponent, command, color, isClickable);
    }
    public static MutableComponent createI18nButtonWithHoverArgs(String translationKey, String hoverTranslationKey, String command, ChatFormatting color, boolean isClickable, Object[] args, Object[] hoverArgs) {
        MutableComponent textComponent = ModUtils.translateWithFallback(translationKey, translationKey, args);
        MutableComponent hoverComponent = ModUtils.translateWithFallback(hoverTranslationKey, hoverTranslationKey, hoverArgs);
        return createButton(textComponent, hoverComponent, command, color, isClickable);
    }

}