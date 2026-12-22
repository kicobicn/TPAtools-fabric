package com.kicobicn.TPATools.gui;

import com.kicobicn.TPATools.Commands.HomeHandler;
import com.kicobicn.TPATools.Commands.TPAHandler;
import com.kicobicn.TPATools.Commands.WarpHandler;
import com.kicobicn.TPATools.config.ModConfigs;
import com.kicobicn.TPATools.util.ModUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.ResolvableProfile;

import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * 箱子类菜单（服务端驱动，原版客户端即可用）。
 *
 * <p>与 {@code ModChatMenus} 中所有聊天栏菜单一一对应，由 {@code config.menustyle} 控制
 * 使用聊天栏菜单还是箱子菜单（chat / chest）。使用原版 {@link MenuType#GENERIC_9x3} 打开，
 * 没装模组的客户端也能正常显示；点击由服务端自定义的 {@link ActionMenu#clicked} 拦截并执行对应动作，
 * 不会真的移动物品。</p>
 */
public final class ChestMenus {

    private static final int MENU_SIZE = 27;

    private ChestMenus() {
    }

    /** 点击动作：拿到当前玩家、鼠标按键（0 左键 / 1 右键）与点击类型。 */
    @FunctionalInterface
    public interface MenuAction {
        void run(ServerPlayer player, int button, ContainerInput clickType);
    }

    // ==================== 菜单构造辅助 ====================

    private static final class MenuBuilder {
        private final Map<Integer, ItemStack> items = new LinkedHashMap<>();
        private final Map<Integer, MenuAction> actions = new HashMap<>();

        MenuBuilder put(int slot, ItemStack stack, MenuAction action) {
            items.put(slot, stack);
            if (action != null) {
                actions.put(slot, action);
            }
            return this;
        }

        MenuBuilder put(int slot, ItemStack stack) {
            return put(slot, stack, null);
        }

        void open(ServerPlayer player, Component title) {
            SimpleContainer container = new SimpleContainer(MENU_SIZE);
            for (Map.Entry<Integer, ItemStack> entry : items.entrySet()) {
                int slot = entry.getKey();
                if (slot >= 0 && slot < MENU_SIZE) {
                    container.setItem(slot, entry.getValue());
                }
            }
            player.openMenu(new SimpleMenuProvider(
                    (id, inventory, p) -> new ActionMenu(id, inventory, player, container, actions),
                    title));
        }
    }

    private static ItemStack named(Item item, Component name, Component... lore) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.CUSTOM_NAME, name);
        if (lore.length > 0) {
            List<Component> lines = new ArrayList<>();
            for (Component line : lore) {
                if (line != null) {
                    lines.add(line);
                }
            }
            if (!lines.isEmpty()) {
                stack.set(DataComponents.LORE, new ItemLore(lines));
            }
        }
        return stack;
    }

    private static ItemStack selected(boolean selected, Item item, Component name, Component... lore) {
        ItemStack stack = named(item, name, lore);
        if (selected) {
            stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        }
        return stack;
    }

    private static ItemStack optionItem(boolean selected, String nameKey, String nameFallback,
                                        String hoverKey, String hoverFallback, Object... nameArgs) {
        return optionItemWithLore(selected, nameKey, nameFallback, hoverKey, hoverFallback, null, nameArgs);
    }

    private static ItemStack optionItemWithLore(boolean selected, String nameKey, String nameFallback,
                                                String hoverKey, String hoverFallback, Component extraLore,
                                                Object... nameArgs) {
        MutableComponent name = text(nameKey, nameFallback, nameArgs);
        Component hover = text(hoverKey, hoverFallback);
        Item item = selected ? Items.DYE.lime() : Items.DYE.gray();
        if (extraLore != null) {
            return selected(selected, item, name, hover, extraLore);
        }
        return selected(selected, item, name, hover);
    }

    private static ItemStack customItem(Item item, String nameKey, String nameFallback,
                                        String hoverKey, String hoverFallback) {
        return named(item, text(nameKey, nameFallback), text(hoverKey, hoverFallback));
    }

    private static ItemStack closeItem() {
        return named(Items.BARRIER, text("menu.tpatools.chest.button.close", "Close"),
                text("menu.tpatools.chest.hover.close", "Close this menu"));
    }

    private static ItemStack backItem() {
        return named(Items.ARROW, text("menu.tpatools.chest.button.goback", "Back"),
                text("menu.tpatools.chest.hover.goback", "Back to the previous menu"));
    }

    private static ItemStack infoItem(Item item, String nameKey, String nameFallback, Object... args) {
        return named(item, text(nameKey, nameFallback, args));
    }

    private static MutableComponent text(String key, String fallback, Object... args) {
        return ModUtils.translateWithFallback(key, fallback, args);
    }

    private static MutableComponent onOff(boolean value) {
        return text(value ? "menu.tpatools.config.value.enabled" : "menu.tpatools.config.value.disabled",
                value ? "Enabled" : "Disabled");
    }

    private static MenuAction command(String command) {
        return (player, button, clickType) -> runCommand(player, command);
    }

    private static MenuAction open(Consumer<ServerPlayer> opener) {
        return (player, button, clickType) -> opener.accept(player);
    }

    private static void runCommand(ServerPlayer player, String command) {
        // 兼容带或不带前导 "/" 的命令写法，避免拼出 "//tpatools ..." 导致未知指令
        String normalized = command.startsWith("/") ? command.substring(1) : command;
        player.level().getServer().getCommands()
                .performPrefixedCommand(player.createCommandSourceStack(), "/" + normalized);
    }

    private static MenuAction closeAction() {
        return (player, button, clickType) -> player.closeContainer();
    }

    /** 需要输入参数的操作：关闭箱子后发送一条可点击补全命令的聊天提示。 */
    private static MenuAction suggest(String command) {
        return (player, button, clickType) -> {
            MutableComponent msg = Component.literal("")
                    .append(text("menu.tpatools.chest.suggest_prompt", "Click to complete the command: "))
                    .append(Component.literal("[" + command + "]")
                            .withStyle(style -> style
                                    .withColor(ChatFormatting.AQUA)
                                    .withClickEvent(new ClickEvent.SuggestCommand(command))
                                    .withHoverEvent(new HoverEvent.ShowText(
                                            text("menu.tpatools.chest.hover.suggest",
                                                    "Click to fill the command into the chat box")))));
            player.sendSystemMessage(msg);
        };
    }

    private static String cleanName(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim();
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            s = s.substring(1, s.length() - 1).replace("\\\"", "\"").replace("\\\\", "\\");
        }
        return s;
    }

    private static String playerName(MinecraftServer server, UUID uuid) {
        return ModUtils.resolvePlayerName(uuid, null);
    }

    /** 带皮肤与自定义名称的玩家头颅。 */
    private static ItemStack playerHead(ServerPlayer target, Component name, Component... lore) {
        ItemStack stack = named(Items.PLAYER_HEAD, name, lore);
        stack.set(DataComponents.PROFILE, ResolvableProfile.createResolved(target.getGameProfile()));
        return stack;
    }

    /** 离线玩家的头颅（按名字生成未解析档案，客户端会尝试显示默认/缓存皮肤）。 */
    private static ItemStack playerHeadByName(String name, Component displayName, Component... lore) {
        ItemStack stack = named(Items.PLAYER_HEAD, displayName, lore);
        stack.set(DataComponents.PROFILE, ResolvableProfile.createUnresolved(name));
        return stack;
    }

    // ==================== 根 / 设置菜单 ====================

    public static void openSettingsMenu(ServerPlayer player) {
        MenuBuilder b = new MenuBuilder();
        boolean op = CommandPermissionLevels.LEVEL_GAMEMASTERS.check(player.permissions());
        if (op) {
            b.put(11, named(Items.COMMAND_BLOCK, text("menu.tpatools.config.button.configmenu", "[Configuration Settings]"),
                            text("menu.tpatools.config.hover.configmenu", "Click to view all configurable options(Only OP can use)")),
                    open(ChestMenus::openConfigsMenu));
            b.put(13, named(Items.REDSTONE, text("menu.tpatools.config.button.debugmode", "[Debug Mode]"),
                            text("menu.tpatools.config.hover.debugmode", "For server administrators only")),
                    open(ChestMenus::openDebugMenu));
        }
        b.put(15, named(Items.BOOK, text("menu.tpatools.config.button.about", "[About]"),
                        text("menu.tpatools.config.hover.about", "Click to view about information and author's message")),
                open(ChestMenus::openAboutMenu));
        b.put(26, closeItem(), closeAction());
        b.open(player, text("menu.tpatools.config.title.main", "TPATools Control Panel"));
    }

    public static void openConfigsMenu(ServerPlayer player) {
        if (!CommandPermissionLevels.LEVEL_GAMEMASTERS.check(player.permissions())) {
            return;
        }
        MenuBuilder b = new MenuBuilder();
        b.put(0, named(Items.BOOK,
                        text("menu.tpatools.config.button.setlanguage_overview", "Language: %s", ModConfigs.getDefaultLanguage()),
                        text("menu.tpatools.config.hover.setlanguage", "Click to change language")),
                open(ChestMenus::openSetLanguageMenu));
        b.put(1, named(Items.TRIPWIRE_HOOK,
                        text("menu.tpatools.config.button.needop_overview", "[Require-OP Settings]"),
                        text("menu.tpatools.config.hover.needop_menu", "Configure which commands require OP permission")),
                open(ChestMenus::openNeedOpMenu));
        b.put(2, named(Items.LEVER,
                        text("menu.tpatools.config.button.enable_overview", "[Command Switches]"),
                        text("menu.tpatools.config.hover.enable_menu", "Enable or disable commands")),
                open(ChestMenus::openEnableCommandsMenu));
        b.put(3, named(Items.COMPARATOR,
                        text("menu.tpatools.config.button.menustyle_overview", "Menu Style: %s", ModConfigs.getMenuStyle()),
                        text("menu.tpatools.config.hover.menustyle", "Click to change the menu style")),
                open(ChestMenus::openMenuStyleMenu));
        b.put(4, named(Items.REDSTONE,
                        text("menu.tpatools.config.button.debug_overview", "Debug Mode: %s", onOff(ModConfigs.isDebugEnabled())),
                        text("menu.tpatools.config.hover.debugvalue", "Click to toggle debug mode")),
                open(ChestMenus::openDebugMenu));
        b.put(5, named(Items.CLOCK,
                        text("menu.tpatools.config.button.tpacdtime_overview", "TPA Cooldown: %s s", ModConfigs.getCooldownTime() / 1000),
                        text("menu.tpatools.config.hover.tpacdtime", "Click to change TPA cooldown duration")),
                open(ChestMenus::openTPACDTimeMenu));
        b.put(6, named(Items.PAPER,
                        text("menu.tpatools.config.button.tpawaittime_overview", "TPA Timeout: %s s", ModConfigs.getWaitSeconds()),
                        text("menu.tpatools.config.hover.tpawaittime", "Click to change TPA timeout duration")),
                open(ChestMenus::openTPAWaitTimeMenu));
        b.put(7, named(Items.ENDER_PEARL,
                        text("menu.tpatools.config.button.teleportneedtime_overview", "Teleport Delay: %s", onOff(ModConfigs.isTeleportNeedTime())),
                        text("menu.tpatools.config.hover.teleportneedtime", "Click to toggle teleport delay")),
                open(ChestMenus::openTeleportNeedTimeMenu));
        b.put(8, named(Items.CLOCK,
                        text("menu.tpatools.config.button.teleportdelaytime_overview", "Delay Time: %s s", ModConfigs.getTeleportDelayTime()),
                        text("menu.tpatools.config.hover.teleportdelaytime", "Click to set teleport delay time")),
                open(ChestMenus::openTeleportDelayTimeMenu));
        b.put(9, named(Items.SHIELD,
                        text("menu.tpatools.config.button.safeteleport_overview", "Safe Landing: %s", onOff(ModConfigs.isSafeTeleport())),
                        text("menu.tpatools.config.hover.safeteleport", "Click to toggle safe teleport detection")),
                open(ChestMenus::openSafeTeleportMenu));
        b.put(10, named(Items.SADDLE,
                        text("menu.tpatools.config.button.allowteleportrideentity_overview", "Ride Teleport: %s", onOff(ModConfigs.isAllowTeleportRideEntity())),
                        text("menu.tpatools.config.hover.allowteleportrideentity", "Click to toggle ride entity teleport setting")),
                open(ChestMenus::openAllowTeleportRideEntityMenu));
        b.put(11, named(Items.OAK_SIGN,
                        text("menu.tpatools.config.button.setmaxhome_overview", "Max Homes: %s", ModConfigs.getMaxHomes()),
                        text("menu.tpatools.config.hover.setmaxhome", "Click to modify the maximum number of homes allowed")),
                open(ChestMenus::openSetMaxHomeMenu));
        b.put(12, named(Items.NAME_TAG,
                        text("menu.tpatools.config.button.homeinvitecdtime_overview", "Invite Cooldown: %s s", ModConfigs.getHomeInviteCooldown()),
                        text("menu.tpatools.config.hover.homeinvitecdtime", "Click to change home invite cooldown duration")),
                open(ChestMenus::openHomeInviteCDTimeMenu));
        b.put(13, named(Items.MAP,
                        text("menu.tpatools.config.button.homeinviteovertime_overview", "Invite Timeout: %s s", ModConfigs.getHomeInviteTimeout()),
                        text("menu.tpatools.config.hover.homeinviteovertime", "Click to change home invite timeout duration")),
                open(ChestMenus::openHomeInviteOverTimeMenu));
        b.put(14, named(Items.BEACON,
                        text("menu.tpatools.config.button.setmaxwarpcount_overview", "Max Warps: %s", ModConfigs.getMaxWarpCount()),
                        text("menu.tpatools.config.hover.setmaxwarpcount", "Click to modify the maximum number of warps")),
                open(ChestMenus::openMaxWarpCountMenu));
        b.put(15, named(Items.SLIME_BALL,
                        text("menu.tpatools.config.button.rtpscope_overview", "RTP Scope: %s", ModConfigs.getRtpScope()),
                        text("menu.tpatools.config.hover.rtpscope", "Click to change RTP scope")),
                open(ChestMenus::openRTPScopeMenu));
        b.put(16, named(Items.ENDER_EYE,
                        text("menu.tpatools.config.button.rtpcdtime_overview", "RTP Cooldown: %s s", ModConfigs.getRtpCooldownTime()),
                        text("menu.tpatools.config.hover.rtpcdtime", "Click to change RTP cooldown duration")),
                open(ChestMenus::openRTPCooldownTimeMenu));
        b.put(17, named(Items.NAME_TAG,
                        text("menu.tpatools.config.button.fakeplayer_overview", "Fake Player Permission: %s", ModConfigs.getFakePlayerPermission()),
                        text("menu.tpatools.config.hover.fakeplayerpermission", "Click to change fake player teleport permission")),
                open(ChestMenus::openFakePlayerPermissionMenu));
        b.put(19, named(Items.PAPER,
                        text("menu.tpatools.config.button.fakeplayerwhitelist_overview", "Fake Player Whitelist (%s)", ModConfigs.getFakePlayerWhitelist().size()),
                        text("menu.tpatools.config.hover.fakeplayerwhitelist", "Click to manage the fake player whitelist")),
                open(p -> openFakePlayerWhitelistMenu(p, 0)));
        b.put(22, backItem(), open(ChestMenus::openSettingsMenu));
        b.put(26, closeItem(), closeAction());
        b.open(player, text("menu.tpatools.chest.title.config", "TPATools Config"));
    }

    // ==================== 配置子菜单 ====================

    public static void openSetLanguageMenu(ServerPlayer player) {
        MenuBuilder b = new MenuBuilder();
        String[][] langs = {
                {"zh_cn", "menu.tpatools.config.button.setlanguage_1", "[Simplified Chinese]"},
                {"en_us", "menu.tpatools.config.button.setlanguage_2", "[English]"},
                {"fr_fr", "menu.tpatools.config.button.setlanguage_3", "[French]"},
                {"es_es", "menu.tpatools.config.button.setlanguage_4", "[Spanish]"},
                {"pt_br", "menu.tpatools.config.button.setlanguage_5", "[Portuguese]"},
                {"zh_cn_cute", "menu.tpatools.config.button.setlanguage_6", "[Cute Chinese?]"},
        };
        for (int i = 0; i < langs.length; i++) {
            String lang = langs[i][0];
            b.put(i, optionItem(lang.equals(ModConfigs.getDefaultLanguage()),
                            langs[i][1], langs[i][2],
                            "menu.tpatools.config.hover.setlanguage", "Click to change language"),
                    command("/tpatools configs setlanguage " + lang));
        }
        b.put(22, backItem(), open(ChestMenus::openConfigsMenu));
        b.put(26, closeItem(), closeAction());
        b.open(player, text("menu.tpatools.chest.title.setlanguage", "Language"));
    }

    public static void openSetMaxHomeMenu(ServerPlayer player) {
        MenuBuilder b = new MenuBuilder();
        int[] options = {2, 3, 5};
        for (int i = 0; i < options.length; i++) {
            int v = options[i];
            b.put(i, optionItem(ModConfigs.getMaxHomes() == v,
                            "menu.tpatools.config.button.setmaxhome_" + v, "[" + v + "]",
                            "menu.tpatools.config.hover.setmaxhome", "Click to modify the maximum number of homes allowed"),
                    command("/tpatools configs setmaxhome " + v));
        }
        b.put(3, customItem(Items.WRITABLE_BOOK,
                        "menu.tpatools.config.button.setmaxhome", "[Custom]",
                        "menu.tpatools.config.hover.setmaxhome", "Click to enter a custom value"),
                suggest("/tpatools configs setmaxhome "));
        b.put(22, backItem(), open(ChestMenus::openConfigsMenu));
        b.put(26, closeItem(), closeAction());
        b.open(player, text("menu.tpatools.chest.title.setmaxhome", "Max Homes"));
    }

    public static void openNeedOpMenu(ServerPlayer player) {
        MenuBuilder b = new MenuBuilder();
        String[] commands = {"tpa", "home", "grave", "back", "warp", "rtp"};
        for (int i = 0; i < commands.length; i++) {
            String cmd = commands[i];
            boolean needOp = ModConfigs.commandPermissions.getOrDefault(cmd, false);
            b.put(i, optionItemWithLore(needOp, "menu.tpatools.config.button.needop_" + cmd, "[" + cmd + "]",
                            "menu.tpatools.config.hover.needop_" + cmd, "Click to toggle whether /" + cmd + " requires OP",
                            text("menu.tpatools.config.lore.needop", "Requires OP: %s", onOff(needOp))),
                    command("/tpatools configs needop " + cmd + " " + (!needOp)));
        }
        b.put(22, backItem(), open(ChestMenus::openConfigsMenu));
        b.put(26, closeItem(), closeAction());
        b.open(player, text("menu.tpatools.chest.title.needop", "OP Permissions"));
    }

    public static void openEnableCommandsMenu(ServerPlayer player) {
        MenuBuilder b = new MenuBuilder();
        int i = 0;
        for (String cmd : ModConfigs.TOGGLEABLE_COMMANDS) {
            boolean enabled = ModConfigs.isCommandEnabled(cmd);
            b.put(i++, optionItemWithLore(enabled, "menu.tpatools.config.button.enable_cmd", "%s: %s",
                            "menu.tpatools.config.hover.enable_cmd", "Click to toggle this command on or off",
                            text("menu.tpatools.config.lore.command_enabled", "Enabled: %s", onOff(enabled)),
                            cmd, onOff(enabled)),
                    command("/tpatools configs enable " + cmd + " " + (!enabled)));
        }
        b.put(22, backItem(), open(ChestMenus::openConfigsMenu));
        b.put(26, closeItem(), closeAction());
        b.open(player, text("menu.tpatools.chest.title.enable", "Command Switches"));
    }

    public static void openMenuStyleMenu(ServerPlayer player) {
        MenuBuilder b = new MenuBuilder();
        boolean chat = "chat".equals(ModConfigs.getMenuStyle());
        b.put(0, optionItem(chat, "menu.tpatools.config.button.menustyle_chat", "[Chat Menu]",
                        "menu.tpatools.config.hover.menustyle", "Click to change the menu style"),
                command("/tpatools configs menustyle chat"));
        b.put(1, optionItem(!chat, "menu.tpatools.config.button.menustyle_chest", "[Chest Menu]",
                        "menu.tpatools.config.hover.menustyle", "Click to change the menu style"),
                command("/tpatools configs menustyle chest"));
        b.put(22, backItem(), open(ChestMenus::openConfigsMenu));
        b.put(26, closeItem(), closeAction());
        b.open(player, text("menu.tpatools.chest.title.menustyle", "Menu Style"));
    }

    public static void openTPACDTimeMenu(ServerPlayer player) {
        MenuBuilder b = new MenuBuilder();
        int current = (int) (ModConfigs.getCooldownTime() / 1000);
        int[] options = {0, 10, 30};
        for (int i = 0; i < options.length; i++) {
            int v = options[i];
            b.put(i, optionItem(current == v,
                            "menu.tpatools.config.button.tpacdtime_" + v, "[" + v + "]",
                            "menu.tpatools.config.hover.tpacdtime", "Click to change TPA cooldown duration"),
                    command("/tpatools configs tpacdtime " + v));
        }
        b.put(3, customItem(Items.WRITABLE_BOOK,
                        "menu.tpatools.config.button.tpacdtime", "[Custom]",
                        "menu.tpatools.config.hover.tpacdtime", "Click to enter a custom value"),
                suggest("/tpatools configs tpacdtime "));
        b.put(22, backItem(), open(ChestMenus::openConfigsMenu));
        b.put(26, closeItem(), closeAction());
        b.open(player, text("menu.tpatools.chest.title.tpacdtime", "TPA Cooldown"));
    }

    public static void openTPAWaitTimeMenu(ServerPlayer player) {
        MenuBuilder b = new MenuBuilder();
        int current = ModConfigs.getWaitSeconds();
        int[] options = {30, 60};
        for (int i = 0; i < options.length; i++) {
            int v = options[i];
            b.put(i, optionItem(current == v,
                            "menu.tpatools.config.button.tpawaittime_" + v, "[" + v + "]",
                            "menu.tpatools.config.hover.tpawaittime", "Click to change TPA timeout duration"),
                    command("/tpatools configs tpawaittime " + v));
        }
        b.put(2, customItem(Items.WRITABLE_BOOK,
                        "menu.tpatools.config.button.tpawaittime", "[Custom]",
                        "menu.tpatools.config.hover.tpawaittime", "Click to enter a custom value"),
                suggest("/tpatools configs tpawaittime "));
        b.put(22, backItem(), open(ChestMenus::openConfigsMenu));
        b.put(26, closeItem(), closeAction());
        b.open(player, text("menu.tpatools.chest.title.tpawaittime", "TPA Timeout"));
    }

    public static void openHomeInviteCDTimeMenu(ServerPlayer player) {
        MenuBuilder b = new MenuBuilder();
        int current = ModConfigs.getHomeInviteCooldown();
        int[] options = {0, 10, 30};
        for (int i = 0; i < options.length; i++) {
            int v = options[i];
            b.put(i, optionItem(current == v,
                            "menu.tpatools.config.button.homeinvitecdtime_" + v, "[" + v + "]",
                            "menu.tpatools.config.hover.homeinvitecdtime", "Click to change home invite cooldown duration"),
                    command("/tpatools configs homeinvitecdtime " + v));
        }
        b.put(3, customItem(Items.WRITABLE_BOOK,
                        "menu.tpatools.config.button.homeinvitecdtime", "[Custom]",
                        "menu.tpatools.config.hover.homeinvitecdtime", "Click to enter a custom value"),
                suggest("/tpatools configs homeinvitecdtime "));
        b.put(22, backItem(), open(ChestMenus::openConfigsMenu));
        b.put(26, closeItem(), closeAction());
        b.open(player, text("menu.tpatools.chest.title.homeinvitecdtime", "Home Invite Cooldown"));
    }

    public static void openHomeInviteOverTimeMenu(ServerPlayer player) {
        MenuBuilder b = new MenuBuilder();
        int current = ModConfigs.getHomeInviteTimeout();
        int[] options = {30, 60, 120};
        for (int i = 0; i < options.length; i++) {
            int v = options[i];
            b.put(i, optionItem(current == v,
                            "menu.tpatools.config.button.homeinviteovertime_" + v, "[" + v + "]",
                            "menu.tpatools.config.hover.homeinviteovertime", "Click to change home invite timeout duration"),
                    command("/tpatools configs homeinviteovertime " + v));
        }
        b.put(3, customItem(Items.WRITABLE_BOOK,
                        "menu.tpatools.config.button.homeinviteovertime", "[Custom]",
                        "menu.tpatools.config.hover.homeinviteovertime", "Click to enter a custom value"),
                suggest("/tpatools configs homeinviteovertime "));
        b.put(22, backItem(), open(ChestMenus::openConfigsMenu));
        b.put(26, closeItem(), closeAction());
        b.open(player, text("menu.tpatools.chest.title.homeinviteovertime", "Home Invite Timeout"));
    }

    public static void openRTPScopeMenu(ServerPlayer player) {
        MenuBuilder b = new MenuBuilder();
        int current = ModConfigs.getRtpScope();
        int[] options = {10000, 20000, 50000, 100000};
        for (int i = 0; i < options.length; i++) {
            int v = options[i];
            b.put(i, optionItem(current == v,
                            "menu.tpatools.config.button.rtpscope_" + v, "[" + v + "]",
                            "menu.tpatools.config.hover.rtpscope", "Click to change RTP scope"),
                    command("/tpatools configs rtpscope " + v));
        }
        b.put(4, customItem(Items.WRITABLE_BOOK,
                        "menu.tpatools.config.button.rtpscope_custom", "[Custom]",
                        "menu.tpatools.config.hover.rtpscope", "Click to enter a custom value"),
                suggest("/tpatools configs rtpscope "));
        b.put(22, backItem(), open(ChestMenus::openConfigsMenu));
        b.put(26, closeItem(), closeAction());
        b.open(player, text("menu.tpatools.chest.title.rtpscope", "RTP Scope"));
    }

    public static void openRTPCooldownTimeMenu(ServerPlayer player) {
        MenuBuilder b = new MenuBuilder();
        int current = ModConfigs.getRtpCooldownTime();
        int[] options = {30, 60, 120};
        for (int i = 0; i < options.length; i++) {
            int v = options[i];
            b.put(i, optionItem(current == v,
                            "menu.tpatools.config.button.rtpcdtime_" + v, "[" + v + "]",
                            "menu.tpatools.config.hover.rtpcdtime", "Click to change RTP cooldown duration"),
                    command("/tpatools configs rtpcdtime " + v));
        }
        b.put(3, customItem(Items.WRITABLE_BOOK,
                        "menu.tpatools.config.button.rtpcdtime_custom", "[Custom]",
                        "menu.tpatools.config.hover.rtpcdtime", "Click to enter a custom value"),
                suggest("/tpatools configs rtpcdtime "));
        b.put(22, backItem(), open(ChestMenus::openConfigsMenu));
        b.put(26, closeItem(), closeAction());
        b.open(player, text("menu.tpatools.chest.title.rtpcd", "RTP Cooldown"));
    }

    public static void openMaxWarpCountMenu(ServerPlayer player) {
        MenuBuilder b = new MenuBuilder();
        int current = ModConfigs.getMaxWarpCount();
        for (int i = 0; i < 5; i++) {
            int v = i + 1;
            b.put(i, optionItem(current == v,
                            "menu.tpatools.config.button.setmaxwarpcount_" + v, "[" + v + "]",
                            "menu.tpatools.config.hover.setmaxwarpcount", "Click to modify the maximum number of warps"),
                    command("/tpatools configs setmaxwarpcount " + v));
        }
        b.put(5, customItem(Items.WRITABLE_BOOK,
                        "menu.tpatools.config.button.setmaxwarpcount_custom", "[Custom]",
                        "menu.tpatools.config.hover.setmaxwarpcount", "Click to enter a custom value"),
                suggest("/tpatools configs setmaxwarpcount "));
        b.put(22, backItem(), open(ChestMenus::openConfigsMenu));
        b.put(26, closeItem(), closeAction());
        b.open(player, text("menu.tpatools.chest.title.maxwarp", "Max Warps"));
    }

    public static void openTeleportDelayTimeMenu(ServerPlayer player) {
        MenuBuilder b = new MenuBuilder();
        int current = ModConfigs.getTeleportDelayTime();
        int[] options = {3, 5};
        for (int i = 0; i < options.length; i++) {
            int v = options[i];
            b.put(i, optionItem(current == v,
                            "menu.tpatools.config.button.teleportdelaytime_" + v, "[" + v + "]",
                            "menu.tpatools.config.hover.teleportdelaytime", "Click to set teleport delay time"),
                    command("/tpatools configs teleportdelaytime " + v));
        }
        b.put(2, customItem(Items.WRITABLE_BOOK,
                        "menu.tpatools.config.button.teleportdelaytime_custom", "[Custom]",
                        "menu.tpatools.config.hover.teleportdelaytime", "Click to enter a custom value"),
                suggest("/tpatools configs teleportdelaytime "));
        b.put(22, backItem(), open(ChestMenus::openConfigsMenu));
        b.put(26, closeItem(), closeAction());
        b.open(player, text("menu.tpatools.chest.title.tpdelay", "Teleport Delay Time"));
    }

    public static void openAllowTeleportRideEntityMenu(ServerPlayer player) {
        openBooleanMenu(player, ModConfigs.isAllowTeleportRideEntity(),
                "menu.tpatools.config.hover.allowteleportrideentity", "Click to toggle ride entity teleport setting",
                "/tpatools configs allowteleportrideentity ",
                "menu.tpatools.chest.title.ride", "Ride Teleport");
    }

    public static void openSafeTeleportMenu(ServerPlayer player) {
        openBooleanMenu(player, ModConfigs.isSafeTeleport(),
                "menu.tpatools.config.hover.safeteleport", "Click to toggle safe teleport detection",
                "/tpatools configs safeteleport ",
                "menu.tpatools.chest.title.safe", "Safe Landing");
    }

    public static void openTeleportNeedTimeMenu(ServerPlayer player) {
        openBooleanMenu(player, ModConfigs.isTeleportNeedTime(),
                "menu.tpatools.config.hover.teleportneedtime", "Click to toggle teleport delay",
                "/tpatools configs teleportneedtime ",
                "menu.tpatools.chest.title.tpneedtime", "Teleport Delay");
    }

    public static void openDebugMenu(ServerPlayer player) {
        MenuBuilder b = new MenuBuilder();
        boolean enabled = ModConfigs.isDebugEnabled();
        b.put(0, optionItem(!enabled, "menu.tpatools.config.button.debugvalue.false", "[false]",
                        "menu.tpatools.config.hover.debugvalue.false", "Click to enable debug mode"),
                command("/tpatools debug false"));
        b.put(1, optionItem(enabled, "menu.tpatools.config.button.debugvalue.true", "[true]",
                        "menu.tpatools.config.hover.debugvalue.true", "Click to disable debug mode"),
                command("/tpatools debug true"));
        b.put(22, backItem(), open(ChestMenus::openSettingsMenu));
        b.put(26, closeItem(), closeAction());
        b.open(player, text("menu.tpatools.chest.title.debug", "Debug Mode"));
    }

    private static void openBooleanMenu(ServerPlayer player, boolean current, String hoverKey, String hoverFallback,
                                        String commandPrefix, String titleKey, String titleFallback) {
        MenuBuilder b = new MenuBuilder();
        b.put(0, optionItem(current, "menu.tpatools.config.value.enabled", "Enabled",
                        hoverKey, hoverFallback),
                command(commandPrefix + "true"));
        b.put(1, optionItem(!current, "menu.tpatools.config.value.disabled", "Disabled",
                        hoverKey, hoverFallback),
                command(commandPrefix + "false"));
        b.put(22, backItem(), open(ChestMenus::openConfigsMenu));
        b.put(26, closeItem(), closeAction());
        b.open(player, text(titleKey, titleFallback));
    }

    public static void openFakePlayerPermissionMenu(ServerPlayer player) {
        MenuBuilder b = new MenuBuilder();
        String current = ModConfigs.getFakePlayerPermission();
        String[] modes = {"all", "ops", "whitelist"};
        for (int i = 0; i < modes.length; i++) {
            String mode = modes[i];
            b.put(i, optionItem(mode.equals(current),
                            "menu.tpatools.config.button.fakeplayerpermission_" + mode, "[" + mode + "]",
                            "menu.tpatools.config.hover.fakeplayerpermission", "Click to change fake player teleport permission"),
                    command("/tpatools configs fakeplayerpermission " + mode));
        }
        b.put(4, named(Items.PAPER,
                        text("menu.tpatools.config.button.fakeplayerwhitelist_menu", "[Whitelist Management]"),
                        text("menu.tpatools.config.hover.fakeplayerwhitelist", "Click to manage the fake player whitelist")),
                open(p -> openFakePlayerWhitelistMenu(p, 0)));
        b.put(22, backItem(), open(ChestMenus::openConfigsMenu));
        b.put(26, closeItem(), closeAction());
        b.open(player, text("menu.tpatools.chest.title.fakeplayer", "Fake Player Permission"));
    }

    public static void openFakePlayerWhitelistMenu(ServerPlayer player, int page) {
        List<ModConfigs.WhitelistEntry> entries = ModConfigs.getFakePlayerWhitelist();
        MenuBuilder b = new MenuBuilder();
        int perPage = 18;
        int totalPages = Math.max(1, (entries.size() + perPage - 1) / perPage);
        int current = Math.max(0, Math.min(page, totalPages - 1));
        MinecraftServer server = player.level().getServer();
        if (entries.isEmpty()) {
            b.put(4, named(Items.PAPER, text("menu.tpatools.config.whitelist.empty", "The fake player whitelist is empty.")));
        } else {
            for (int i = 0; i < perPage && current * perPage + i < entries.size(); i++) {
                ModConfigs.WhitelistEntry entry = entries.get(current * perPage + i);
                String name = entry.name != null ? entry.name : String.valueOf(entry.uuid);
                ServerPlayer online = null;
                if (entry.uuid != null) {
                    try {
                        online = server.getPlayerList().getPlayer(UUID.fromString(entry.uuid));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
                Component displayName = Component.literal(name).withStyle(ChatFormatting.AQUA);
                Component lore = text("menu.tpatools.chest.lore.whitelist_entry", "Click to remove %s from the whitelist", name);
                ItemStack head = online != null
                        ? playerHead(online, displayName, lore)
                        : playerHeadByName(name, displayName, lore);
                b.put(i, head, command("tpatools configs fakeplayerwhitelist remove " + name));
            }
        }
        if (current > 0) {
            b.put(18, named(Items.ARROW, text("menu.tpatools.home.button.previouspage", "[Previous Page]"),
                            text("menu.tpatools.home.hover.previouspage", "Click to go to the previous page")),
                    open(p -> openFakePlayerWhitelistMenu(p, current - 1)));
        }
        if (totalPages > 1) {
            b.put(21, named(Items.PAPER, text("menu.tpatools.chest.button.page", "Page %s/%s", current + 1, totalPages)));
        }
        if (current + 1 < totalPages) {
            b.put(24, named(Items.ARROW, text("menu.tpatools.home.button.nextpage", "[Next Page]"),
                            text("menu.tpatools.home.hover.nextpage", "Click to go to the next page")),
                    open(p -> openFakePlayerWhitelistMenu(p, current + 1)));
        }
        b.put(20, named(Items.PLAYER_HEAD,
                        text("menu.tpatools.chest.button.whitelist_add", "[Add Player]"),
                        text("menu.tpatools.chest.hover.whitelist_add", "Click to choose an online player to add")),
                open(p -> openFakePlayerWhitelistAddMenu(p, 0)));
        b.put(22, backItem(), open(ChestMenus::openFakePlayerPermissionMenu));
        b.put(26, closeItem(), closeAction());
        b.open(player, text("menu.tpatools.chest.title.fakeplayerwhitelist", "Fake Player Whitelist"));
    }

    public static void openFakePlayerWhitelistAddMenu(ServerPlayer player, int page) {
        MinecraftServer server = player.level().getServer();
        List<ServerPlayer> candidates = new ArrayList<>();
        List<ModConfigs.WhitelistEntry> entries = ModConfigs.getFakePlayerWhitelist();
        for (ServerPlayer online : server.getPlayerList().getPlayers()) {
            boolean inList = false;
            for (ModConfigs.WhitelistEntry entry : entries) {
                if ((entry.name != null && entry.name.equalsIgnoreCase(online.getName().getString()))
                        || (entry.uuid != null && entry.uuid.equalsIgnoreCase(online.getUUID().toString()))) {
                    inList = true;
                    break;
                }
            }
            if (!inList) {
                candidates.add(online);
            }
        }
        candidates.sort(Comparator.comparing(p -> p.getName().getString(), String.CASE_INSENSITIVE_ORDER));
        MenuBuilder b = new MenuBuilder();
        if (candidates.isEmpty()) {
            b.put(4, named(Items.PAPER, text("menu.tpatools.config.whitelist.no_candidates", "No online players available to add.")));
        } else {
            int perPage = 18;
            int totalPages = Math.max(1, (candidates.size() + perPage - 1) / perPage);
            int current = Math.max(0, Math.min(page, totalPages - 1));
            for (int i = 0; i < perPage && current * perPage + i < candidates.size(); i++) {
                ServerPlayer target = candidates.get(current * perPage + i);
                String name = target.getName().getString();
                b.put(i, playerHead(target, Component.literal(name).withStyle(ChatFormatting.AQUA),
                                text("menu.tpatools.chest.lore.whitelist_add", "Click to add %s to the whitelist", name)),
                        command("tpatools configs fakeplayerwhitelist add " + name));
            }
            if (current > 0) {
                b.put(18, named(Items.ARROW, text("menu.tpatools.home.button.previouspage", "[Previous Page]"),
                                text("menu.tpatools.home.hover.previouspage", "Click to go to the previous page")),
                        open(p -> openFakePlayerWhitelistAddMenu(p, current - 1)));
            }
            if (totalPages > 1) {
                b.put(21, named(Items.PAPER, text("menu.tpatools.chest.button.page", "Page %s/%s", current + 1, totalPages)));
            }
            if (current + 1 < totalPages) {
                b.put(24, named(Items.ARROW, text("menu.tpatools.home.button.nextpage", "[Next Page]"),
                                text("menu.tpatools.home.hover.nextpage", "Click to go to the next page")),
                        open(p -> openFakePlayerWhitelistAddMenu(p, current + 1)));
            }
        }
        b.put(22, backItem(), open(p -> openFakePlayerWhitelistMenu(p, 0)));
        b.put(26, closeItem(), closeAction());
        b.open(player, text("menu.tpatools.chest.title.fakeplayerwhitelist_add", "Add Player to Whitelist"));
    }

    public static void openAboutMenu(ServerPlayer player) {
        MenuBuilder b = new MenuBuilder();
        b.put(4, named(Items.BOOK, text("menu.tpatools.config.button.about", "[About]"),
                text("menu.tpatools.about.main", "Thanx for using TPATools. Your translation maybe not complete.")));
        b.put(10, named(Items.KNOWLEDGE_BOOK,
                        text("menu.tpatools.about.url.mcmod", "[MCMod Wiki Page]"),
                        text("menu.tpatools.about.hover.url.mcmod", "Click to open the MCMod Wiki Page.Only for Chinese players.")),
                sendLink("https://www.mcmod.cn/class/22216.html",
                        "menu.tpatools.about.url.mcmod", "[MCMod Wiki Page]",
                        "menu.tpatools.about.hover.url.mcmod", "Click to open the MCMod Wiki Page.Only for Chinese players."));
        b.put(12, named(Items.BOOK,
                        text("menu.tpatools.about.url.modrinth", "[Modrinth Page]"),
                        text("menu.tpatools.about.hover.url.modrinth", "Click to open the Modrinth Page.")),
                sendLink("https://modrinth.com/mod/tpatools",
                        "menu.tpatools.about.url.modrinth", "[Modrinth Page]",
                        "menu.tpatools.about.hover.url.modrinth", "Click to open the Modrinth Page."));
        b.put(14, named(Items.BOOK,
                        text("menu.tpatools.about.url.github", "[GitHub issue Page]"),
                        text("menu.tpatools.about.hover.url.github", "Click to open the GitHub issue Page.")),
                sendLink("https://github.com/kicobicn/TPATools/issues",
                        "menu.tpatools.about.url.github", "[GitHub issue Page]",
                        "menu.tpatools.about.hover.url.github", "Click to open the GitHub issue Page."));
        b.put(22, backItem(), open(ChestMenus::openSettingsMenu));
        b.put(26, closeItem(), closeAction());
        b.open(player, text("menu.tpatools.chest.title.about", "About TPATools"));
    }

    private static MenuAction sendLink(String url, String textKey, String textFallback,
                                       String hoverKey, String hoverFallback) {
        return (player, button, clickType) -> {
            MutableComponent link = text(textKey, textFallback)
                    .withStyle(style -> style
                            .withColor(ChatFormatting.AQUA)
                            .withClickEvent(new ClickEvent.OpenUrl(URI.create(url)))
                            .withHoverEvent(new HoverEvent.ShowText(text(hoverKey, hoverFallback))));
            player.sendSystemMessage(link);
        };
    }

    // ==================== 家菜单 ====================

    public static void openHomeMenu(ServerPlayer player) {
        MenuBuilder b = new MenuBuilder();
        b.put(10, named(Items.OAK_SIGN, text("menu.tpatools.home.button.sethome", "[Set Home]"),
                        text("menu.tpatools.home.hover.sethome", "Click to set home")),
                suggest("/home set "));
        b.put(12, named(Items.GRASS_BLOCK, text("menu.tpatools.home.button.managehome", "[Manage My Homes]"),
                        text("menu.tpatools.home.hover.managehome", "Click to view your list of homes")),
                open(p -> openOwnHomesList(p, 0)));
        b.put(13, named(Items.COMPASS, text("menu.tpatools.home.button.visitother", "[Visit Others' Homes]"),
                        text("menu.tpatools.home.hover.visitother", "Click to view publicly available homes")),
                open(p -> openPublicHomesList(p, 0)));
        b.put(14, named(Items.CHEST, text("menu.tpatools.home.button.sharedouthomes", "[Homes I've Shared]"),
                        text("menu.tpatools.home.hover.sharedouthomes", "Click to view homes you've shared with others")),
                open(p -> openSharedOutList(p, 0)));
        b.put(15, named(Items.ENDER_CHEST, text("menu.tpatools.home.button.sharedinhomes", "[Homes Shared With Me]"),
                        text("menu.tpatools.home.hover.sharedinhomes", "Click to view homes shared with you")),
                open(p -> openSharedInList(p, 0)));
        b.put(26, closeItem(), closeAction());
        b.open(player, text("menu.tpatools.chest.title.home", "My Homes"));
    }

    private static void addListPageButtons(MenuBuilder b, int page, int totalPages,
                                           Consumer<ServerPlayer> prev, Consumer<ServerPlayer> next,
                                           Consumer<ServerPlayer> parent) {
        if (page > 0) {
            b.put(18, named(Items.ARROW, text("menu.tpatools.home.button.previouspage", "[Previous Page]"),
                    text("menu.tpatools.home.hover.previouspage", "Click to go to the previous page")),
                    open(prev));
        } else if (totalPages > 1) {
            b.put(18, named(Items.STAINED_GLASS_PANE.gray(), text("menu.tpatools.home.button.previouspage", "[Previous Page]")));
        }
        if (totalPages > 1) {
            b.put(21, named(Items.PAPER, text("menu.tpatools.chest.button.page", "Page %s/%s", page + 1, totalPages)));
        }
        if (page + 1 < totalPages) {
            b.put(24, named(Items.ARROW, text("menu.tpatools.home.button.nextpage", "[Next Page]"),
                    text("menu.tpatools.home.hover.nextpage", "Click to go to the next page")),
                    open(next));
        } else if (totalPages > 1) {
            b.put(24, named(Items.STAINED_GLASS_PANE.gray(), text("menu.tpatools.home.button.nextpage", "[Next Page]")));
        }
        b.put(parentSlot(), backItem(), open(parent));
        b.put(26, closeItem(), closeAction());
    }

    private static int parentSlot() {
        return 22;
    }

    public static void openOwnHomesList(ServerPlayer player, int page) {
        Map<String, HomeHandler.Home> homes = HomeHandler.playerHomes.get(player.getUUID());
        if (homes == null || homes.isEmpty()) {
            player.sendSystemMessage(text("command.tpatools.home.list_empty", "You have no homes set."));
            return;
        }
        List<String> names = new ArrayList<>(homes.keySet());
        names.sort(String.CASE_INSENSITIVE_ORDER);
        int perPage = 18;
        int totalPages = Math.max(1, (names.size() + perPage - 1) / perPage);
        int current = Math.max(0, Math.min(page, totalPages - 1));
        MenuBuilder b = new MenuBuilder();
        for (int i = 0; i < perPage && current * perPage + i < names.size(); i++) {
            String name = names.get(current * perPage + i);
            HomeHandler.Home home = homes.get(name);
            b.put(i, homeItem(player, name, home),
                    (p, button, clickType) -> {
                        if (button == 1 || clickType == ContainerInput.QUICK_MOVE) {
                            openHomeDetail(p, name, current);
                        } else {
                            runCommand(p, "home tp " + name);
                        }
                    });
        }
        addListPageButtons(b, current, totalPages,
                p -> openOwnHomesList(p, current - 1),
                p -> openOwnHomesList(p, current + 1),
                ChestMenus::openHomeMenu);
        b.open(player, text("menu.tpatools.chest.title.myhomes", "My Homes"));
    }

    private static ItemStack homeItem(ServerPlayer player, String name, HomeHandler.Home home) {
        Map<String, HomeHandler.PublicHomeInfo> publicHomes = HomeHandler.publicHomesByOwner.get(player.getUUID().toString());
        boolean isPublic = publicHomes != null && publicHomes.containsKey(name);
        Component loreDim = text("menu.tpatools.chest.lore.dimension", "Dimension: %s", home.position.dimension.toString());
        Component lorePos = text("menu.tpatools.chest.lore.position", "X: %s  Y: %s  Z: %s",
                (int) Math.floor(home.position.x), (int) Math.floor(home.position.y), (int) Math.floor(home.position.z));
        Component state = isPublic ? text("menu.tpatools.home.button.setpublic", "[Public]")
                : text("menu.tpatools.home.button.setprivate", "[Private]");
        Component shared = text("menu.tpatools.home.button.share",
                "[Share <%s players shared>]", home.sharedPlayers.size());
        Component left = text("menu.tpatools.chest.hover.left_click_teleport", "Left click: Teleport");
        Component right = text("menu.tpatools.chest.hover.right_click_details", "Right click: Details");
        return named(Items.OAK_DOOR, Component.literal(name).withStyle(ChatFormatting.AQUA),
                loreDim, lorePos, state, shared, left, right);
    }

    /**
     * 玩家选择器子菜单：分享 / 邀请 / 取消指定玩家分享。
     * 点击玩家后直接执行完整命令（玩家名 + 家名），不再让玩家自己补全指令。
     */
    public static void openHomePlayerSelector(ServerPlayer player, String action, String homeName, int page) {
        Map<String, HomeHandler.Home> homes = HomeHandler.playerHomes.get(player.getUUID());
        if (homes == null || !homes.containsKey(homeName)) {
            player.sendSystemMessage(text("command.tpatools.home.not_found", "Home %s not found!", homeName));
            return;
        }
        HomeHandler.Home home = homes.get(homeName);
        MinecraftServer server = player.level().getServer();
        List<ServerPlayer> onlineTargets = new ArrayList<>();
        List<UUID> unshareTargets = new ArrayList<>();
        if ("unshare".equals(action)) {
            unshareTargets.addAll(home.sharedPlayers);
        } else {
            for (ServerPlayer target : server.getPlayerList().getPlayers()) {
                if (target.getUUID().equals(player.getUUID())) {
                    continue;
                }
                if ("share".equals(action) && home.sharedPlayers.contains(target.getUUID())) {
                    continue;
                }
                onlineTargets.add(target);
            }
            onlineTargets.sort(Comparator.comparing(p -> p.getName().getString(), String.CASE_INSENSITIVE_ORDER));
        }

        int total = "unshare".equals(action) ? unshareTargets.size() : onlineTargets.size();
        int perPage = 18;
        int totalPages = Math.max(1, (total + perPage - 1) / perPage);
        int current = Math.max(0, Math.min(page, totalPages - 1));
        MenuBuilder b = new MenuBuilder();

        if (total == 0) {
            b.put(4, named(Items.PAPER, text("menu.tpatools.chest.no_players", "No selectable players.")));
        } else if ("unshare".equals(action)) {
            for (int i = 0; i < perPage && current * perPage + i < unshareTargets.size(); i++) {
                UUID uuid = unshareTargets.get(current * perPage + i);
                String storedName = home.sharedPlayerNames != null ? home.sharedPlayerNames.get(uuid) : null;
                String name = ModUtils.resolvePlayerName(uuid, storedName);
                ServerPlayer online = server.getPlayerList().getPlayer(uuid);
                Component lore = text("menu.tpatools.chest.lore.select_unshare", "Left click: Revoke %s's access to '%s'", name, homeName);
                Component hover = text("menu.tpatools.chest.hover.select", "Click to execute the command");
                ItemStack head = online != null
                        ? playerHead(online, Component.literal(name).withStyle(ChatFormatting.AQUA), lore, hover)
                        : playerHeadByName(name, Component.literal(name).withStyle(ChatFormatting.AQUA), lore, hover);
                b.put(i, head, command("home unshare " + ModUtils.quoteCommandArgument(name) + " " + ModUtils.quoteCommandArgument(homeName)));
            }
        } else {
            for (int i = 0; i < perPage && current * perPage + i < onlineTargets.size(); i++) {
                ServerPlayer target = onlineTargets.get(current * perPage + i);
                String name = target.getName().getString();
                String loreKey = "share".equals(action) ? "menu.tpatools.chest.lore.select_share" : "menu.tpatools.chest.lore.select_invite";
                String loreFallback = "share".equals(action) ? "Left click: Share home '%s' with %s" : "Left click: Invite %s to visit '%s'";
                Component lore = "share".equals(action)
                        ? text(loreKey, loreFallback, homeName, name)
                        : text(loreKey, loreFallback, name, homeName);
                Component hover = text("menu.tpatools.chest.hover.select", "Click to execute the command");
                b.put(i, playerHead(target, Component.literal(name).withStyle(ChatFormatting.AQUA), lore, hover),
                        command(("share".equals(action) ? "home share " : "home invite invite ")
                                + ModUtils.quoteCommandArgument(name) + " " + ModUtils.quoteCommandArgument(homeName)));
            }
        }

        if (current > 0) {
            b.put(18, named(Items.ARROW, text("menu.tpatools.home.button.previouspage", "[Previous Page]"),
                            text("menu.tpatools.home.hover.previouspage", "Click to go to the previous page")),
                    open(p -> openHomePlayerSelector(p, action, homeName, current - 1)));
        }
        if (totalPages > 1) {
            b.put(21, named(Items.PAPER, text("menu.tpatools.chest.button.page", "Page %s/%s", current + 1, totalPages)));
        }
        if (current + 1 < totalPages) {
            b.put(24, named(Items.ARROW, text("menu.tpatools.home.button.nextpage", "[Next Page]"),
                            text("menu.tpatools.home.hover.nextpage", "Click to go to the next page")),
                    open(p -> openHomePlayerSelector(p, action, homeName, current + 1)));
        }
        b.put(22, backItem(), open(p -> openHomeDetail(p, homeName, 0)));
        b.put(26, closeItem(), closeAction());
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
        b.open(player, text(titleKey, titleFallback));
    }

    public static void openHomeDetail(ServerPlayer player, String homeName, int listPage) {
        Map<String, HomeHandler.Home> homes = HomeHandler.playerHomes.get(player.getUUID());
        if (homes == null || !homes.containsKey(homeName)) {
            player.sendSystemMessage(text("command.tpatools.home.not_found", "Home %s not found!", homeName));
            return;
        }
        HomeHandler.Home home = homes.get(homeName);
        Map<String, HomeHandler.PublicHomeInfo> publicHomes = HomeHandler.publicHomesByOwner.get(player.getUUID().toString());
        boolean isPublic = publicHomes != null && publicHomes.containsKey(homeName);

        MenuBuilder b = new MenuBuilder();
        b.put(4, homeItem(player, homeName, home));
        b.put(9, named(Items.ENDER_PEARL, text("menu.tpatools.home.button.teleport", "[Teleport]"),
                        text("menu.tpatools.home.hover.teleport", "Teleport to this home")),
                command("home tp " + homeName));
        b.put(10, selected(isPublic, isPublic ? Items.DYE.lime() : Items.DYE.gray(),
                        text(isPublic ? "menu.tpatools.home.button.setprivate" : "menu.tpatools.home.button.setpublic",
                                isPublic ? "[Private]" : "[Public]"),
                        text(isPublic ? "menu.tpatools.chest.hover.make_private" : "menu.tpatools.chest.hover.make_public",
                                isPublic ? "Click to make this home private" : "Click to make this home public")),
                command((isPublic ? "home private " : "home public ") + homeName));
        b.put(11, named(Items.NAME_TAG, text("menu.tpatools.home.button.rename", "[Rename]"),
                        text("menu.tpatools.home.hover.rename", "Rename this home")),
                suggest("/home rename " + homeName + " "));
        b.put(12, named(Items.PLAYER_HEAD,
                        text("menu.tpatools.home.button.share", "[Share <%s players shared>]", home.sharedPlayers.size()),
                        text("menu.tpatools.home.hover.share", "Click to share this home with a specific player")),
                open(p -> openHomePlayerSelector(p, "share", homeName, 0)));
        b.put(13, named(Items.PAPER, text("menu.tpatools.home.button.invite", "[Invite]"),
                        text("menu.tpatools.home.hover.invite", "Click to invite a specific player to visit your home")),
                open(p -> openHomePlayerSelector(p, "invite", homeName, 0)));
        b.put(14, named(Items.SHEARS, text("menu.tpatools.home.button.cancelallshare", "[Revoke All Shares]"),
                        text("menu.tpatools.home.hover.cancelallshare", "Click to revoke access for all players this home has shared")),
                command("home unshare " + homeName));
        b.put(15, named(Items.SHEARS, text("menu.tpatools.home.button.cancelplayershare", "[Revoke Share for Player]"),
                        text("menu.tpatools.home.hover.cancelplayershare", "Click to revoke access for a specific player this home has shared")),
                open(p -> openHomePlayerSelector(p, "unshare", homeName, 0)));
        b.put(16, named(Items.TNT, text("menu.tpatools.home.button.delete", "[Delete]"),
                        text("menu.tpatools.home.hover.delete", "Warning: Clicking will permanently delete this home")),
                command("home remove " + homeName));
        b.put(22, backItem(), open(p -> openOwnHomesList(p, listPage)));
        b.put(26, closeItem(), closeAction());
        b.open(player, text("menu.tpatools.chest.title.homedetail", "Home Details"));
    }

    public static void openSharedOutList(ServerPlayer player, int page) {
        Map<String, HomeHandler.Home> homes = HomeHandler.playerHomes.get(player.getUUID());
        if (homes == null || homes.isEmpty()) {
            player.sendSystemMessage(text("command.tpatools.sharelist.out_empty", "You have not shared any homes."));
            return;
        }
        List<String> names = new ArrayList<>();
        for (Map.Entry<String, HomeHandler.Home> entry : homes.entrySet()) {
            if (!entry.getValue().sharedPlayers.isEmpty()) {
                names.add(entry.getKey());
            }
        }
        if (names.isEmpty()) {
            player.sendSystemMessage(text("command.tpatools.sharelist.out_empty", "You have not shared any homes."));
            return;
        }
        names.sort(String.CASE_INSENSITIVE_ORDER);
        int perPage = 18;
        int totalPages = Math.max(1, (names.size() + perPage - 1) / perPage);
        int current = Math.max(0, Math.min(page, totalPages - 1));
        MinecraftServer server = player.level().getServer();
        MenuBuilder b = new MenuBuilder();
        for (int i = 0; i < perPage && current * perPage + i < names.size(); i++) {
            String name = names.get(current * perPage + i);
            HomeHandler.Home home = homes.get(name);
            List<String> sharedNames = new ArrayList<>();
            for (UUID uuid : home.sharedPlayers) {
                String storedName = home.sharedPlayerNames != null ? home.sharedPlayerNames.get(uuid) : null;
                sharedNames.add(ModUtils.resolvePlayerName(uuid, storedName));
            }
            b.put(i, named(Items.CHEST, Component.literal(name).withStyle(ChatFormatting.AQUA),
                            text("menu.tpatools.chest.lore.dimension", "Dimension: %s", home.position.dimension.toString()),
                            text("menu.tpatools.chest.lore.shared_with", "Shared with: %s", String.join(" ", sharedNames)),
                            text("menu.tpatools.chest.hover.left_click_details", "Left click: Details"),
                            text("menu.tpatools.chest.hover.right_click_revoke_all", "Right click: Revoke all shares")),
                    (p, button, clickType) -> {
                        if (button == 1) {
                            runCommand(p, "home unshare " + name);
                        } else {
                            openHomeDetail(p, name, current);
                        }
                    });
        }
        addListPageButtons(b, current, totalPages,
                p -> openSharedOutList(p, current - 1),
                p -> openSharedOutList(p, current + 1),
                ChestMenus::openHomeMenu);
        b.open(player, text("menu.tpatools.chest.title.sharelist_out", "Homes I've Shared"));
    }

    public static void openPublicHomesList(ServerPlayer player, int page) {
        List<HomeHandler.PublicHomeInfo> entries = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        MinecraftServer server = player.level().getServer();
        for (Map<String, HomeHandler.PublicHomeInfo> ownerHomes : HomeHandler.publicHomesByOwner.values()) {
            for (HomeHandler.PublicHomeInfo info : ownerHomes.values()) {
                if (seen.add(info.ownerUUID + ":" + info.homeName)) {
                    entries.add(info);
                }
            }
        }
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
            player.sendSystemMessage(text("command.tpatools.home.otherlist_empty", "No public or shared homes available."));
            return;
        }
        int perPage = 18;
        int totalPages = Math.max(1, (entries.size() + perPage - 1) / perPage);
        int current = Math.max(0, Math.min(page, totalPages - 1));
        MenuBuilder b = new MenuBuilder();
        for (int i = 0; i < perPage && current * perPage + i < entries.size(); i++) {
            HomeHandler.PublicHomeInfo info = entries.get(current * perPage + i);
            Map<String, HomeHandler.Home> ownerHomes = HomeHandler.playerHomes.get(info.ownerUUID);
            if (ownerHomes == null || !ownerHomes.containsKey(info.homeName)) {
                continue;
            }
            HomeHandler.Home home = ownerHomes.get(info.homeName);
            String ownerName = ModUtils.resolvePlayerName(info.ownerUUID, info.ownerName);
            String arg = ownerName + ":" + info.homeName;
            b.put(i, named(Items.GRASS_BLOCK,
                            Component.literal(info.homeName + " (" + ownerName + ")").withStyle(ChatFormatting.AQUA),
                            text("menu.tpatools.chest.lore.dimension", "Dimension: %s", home.position.dimension.toString()),
                            text("menu.tpatools.chest.hover.left_click_teleport", "Left click: Teleport")),
                    command("home otherhome " + arg));
        }
        addListPageButtons(b, current, totalPages,
                p -> openPublicHomesList(p, current - 1),
                p -> openPublicHomesList(p, current + 1),
                ChestMenus::openHomeMenu);
        b.open(player, text("menu.tpatools.chest.title.otherlist", "Public Homes"));
    }

    public static void openSharedInList(ServerPlayer player, int page) {
        List<String[]> entries = new ArrayList<>();
        List<HomeHandler.Home> homes = new ArrayList<>();
        MinecraftServer server = player.level().getServer();
        for (Map.Entry<UUID, Map<String, HomeHandler.Home>> ownerEntry : HomeHandler.playerHomes.entrySet()) {
            UUID ownerUUID = ownerEntry.getKey();
            if (ownerUUID.equals(player.getUUID())) {
                continue;
            }
            String ownerName = null;
            for (Map.Entry<String, HomeHandler.Home> homeEntry : ownerEntry.getValue().entrySet()) {
                if (!homeEntry.getValue().sharedPlayers.contains(player.getUUID())) {
                    continue;
                }
                if (ownerName == null) {
                    ownerName = ModUtils.resolvePlayerName(ownerUUID, homeEntry.getValue().ownerName);
                }
                entries.add(new String[]{ownerName, homeEntry.getKey()});
                homes.add(homeEntry.getValue());
            }
        }
        if (entries.isEmpty()) {
            player.sendSystemMessage(text("command.tpatools.sharelist.in_empty", "No homes are shared with you."));
            return;
        }
        int perPage = 18;
        int totalPages = Math.max(1, (entries.size() + perPage - 1) / perPage);
        int current = Math.max(0, Math.min(page, totalPages - 1));
        MenuBuilder b = new MenuBuilder();
        for (int i = 0; i < perPage && current * perPage + i < entries.size(); i++) {
            String[] entry = entries.get(current * perPage + i);
            HomeHandler.Home home = homes.get(current * perPage + i);
            String arg = entry[0] + ":" + entry[1];
            b.put(i, named(Items.GRASS_BLOCK,
                            Component.literal(entry[1] + " (" + entry[0] + ")").withStyle(ChatFormatting.AQUA),
                            text("menu.tpatools.chest.lore.dimension", "Dimension: %s", home.position.dimension.toString()),
                            text("menu.tpatools.chest.hover.left_click_teleport", "Left click: Teleport")),
                    command("home otherhome " + arg));
        }
        addListPageButtons(b, current, totalPages,
                p -> openSharedInList(p, current - 1),
                p -> openSharedInList(p, current + 1),
                ChestMenus::openHomeMenu);
        b.open(player, text("menu.tpatools.chest.title.sharelist_in", "Homes Shared With Me"));
    }

    // ==================== 地标菜单 ====================

    public static void openWarpMenu(ServerPlayer player) {
        MenuBuilder b = new MenuBuilder();
        b.put(10, named(Items.COMPASS, text("menu.tpatools.warp.button.warp_list", "[Warp List]"),
                        text("menu.tpatools.warp.hover.warp_list", "Click to view warp list")),
                open(p -> openWarpList(p, 0)));
        if (CommandPermissionLevels.LEVEL_GAMEMASTERS.check(player.permissions())) {
            b.put(12, named(Items.OAK_SIGN, text("menu.tpatools.warp.button.setwarp", "[Set Warp]"),
                            text("menu.tpatools.warp.hover.setwarp", "Click to set warp")),
                    suggest("/warp set "));
        }
        b.put(26, closeItem(), closeAction());
        b.open(player, text("menu.tpatools.chest.title.warp", "Warps"));
    }

    public static void openWarpList(ServerPlayer player, int page) {
        if (WarpHandler.warpPoints.isEmpty()) {
            player.sendSystemMessage(text("command.tpatools.warp.no_warps", "No warp points available."));
            return;
        }
        List<String> names = new ArrayList<>(WarpHandler.warpPoints.keySet());
        names.sort(String.CASE_INSENSITIVE_ORDER);
        int perPage = 18;
        int totalPages = Math.max(1, (names.size() + perPage - 1) / perPage);
        int current = Math.max(0, Math.min(page, totalPages - 1));
        boolean op = CommandPermissionLevels.LEVEL_GAMEMASTERS.check(player.permissions());
        MenuBuilder b = new MenuBuilder();
        for (int i = 0; i < perPage && current * perPage + i < names.size(); i++) {
            String name = names.get(current * perPage + i);
            WarpHandler.WarpPoint warp = WarpHandler.warpPoints.get(name);
            b.put(i, named(Items.COMPASS, Component.literal(name).withStyle(ChatFormatting.AQUA),
                            text("menu.tpatools.chest.lore.dimension", "Dimension: %s", warp.dimension.toString()),
                            text("menu.tpatools.chest.lore.position", "X: %s  Y: %s  Z: %s",
                                    (int) Math.floor(warp.x), (int) Math.floor(warp.y), (int) Math.floor(warp.z)),
                            text("menu.tpatools.chest.hover.left_click_teleport", "Left click: Teleport"),
                            op ? text("menu.tpatools.warp.hover.remove", "Remove this warp") : null),
                    (p, button, clickType) -> {
                        if (button == 1 && op) {
                            runCommand(p, "warp remove " + ModUtils.quoteCommandArgument(name));
                        } else {
                            runCommand(p, "warp tp " + ModUtils.quoteCommandArgument(name));
                        }
                    });
        }
        addListPageButtons(b, current, totalPages,
                p -> openWarpList(p, current - 1),
                p -> openWarpList(p, current + 1),
                ChestMenus::openWarpMenu);
        b.open(player, text("menu.tpatools.chest.title.warplist", "Warps"));
    }

    // ==================== TPA 菜单 ====================

    public static void openTPAMenu(ServerPlayer player) {
        openTPAMenu(player, 0);
    }

    public static void openTPAMenu(ServerPlayer player, int page) {
        MenuBuilder b = new MenuBuilder();
        List<TPAHandler.TPARequest> pending = TPAHandler.requests.get(player.getUUID());
        List<TPAHandler.TPARequest> list = pending == null ? new ArrayList<>() : new ArrayList<>(pending);
        int perPage = 18;
        int totalPages = Math.max(1, (list.size() + perPage - 1) / perPage);
        int current = Math.max(0, Math.min(page, totalPages - 1));

        if (list.isEmpty()) {
            b.put(4, named(Items.PAPER, text("menu.tpatools.tpa.no_pending", "No pending TPA requests.")));
        } else {
            for (int i = 0; i < perPage && current * perPage + i < list.size(); i++) {
                TPAHandler.TPARequest request = list.get(current * perPage + i);
                String senderName = request.sender.getName().getString();
                b.put(i, named(Items.PLAYER_HEAD,
                                text(request.isTPHere ? "menu.tpatools.tpa.request_tpahere" : "menu.tpatools.tpa.request_tpa",
                                        request.isTPHere ? "%s wants you to teleport to them" : "%s wants to teleport to you",
                                        senderName),
                                text("menu.tpatools.chest.hover.left_accept_right_deny",
                                        "Left click: Accept  |  Right click: Deny")),
                        (p, button, clickType) -> {
                            if (button == 1) {
                                runCommand(p, "tpadeny " + senderName);
                            } else {
                                runCommand(p, "tpaccept " + senderName);
                            }
                        });
            }
        }

        boolean receiving = TPAHandler.isTPAReceivingEnabled(player);
        b.put(19, optionItem(receiving, "menu.tpatools.tpa.button.toggle", "[Toggle TPA Receiving]",
                        "menu.tpatools.tpa.hover.toggle", "Click to toggle whether you receive TPA requests"),
                command("tpatoggle"));
        if (totalPages > 1) {
            if (current > 0) {
                b.put(18, named(Items.ARROW, text("menu.tpatools.home.button.previouspage", "[Previous Page]")),
                        open(p -> openTPAMenu(p, current - 1)));
            }
            b.put(21, named(Items.PAPER, text("menu.tpatools.chest.button.page", "Page %s/%s", current + 1, totalPages)));
            if (current + 1 < totalPages) {
                b.put(24, named(Items.ARROW, text("menu.tpatools.home.button.nextpage", "[Next Page]")),
                        open(p -> openTPAMenu(p, current + 1)));
            }
        }
        b.put(26, closeItem(), closeAction());
        b.open(player, text("menu.tpatools.chest.title.tpa", "TPA Menu"));
    }

    // ==================== 玩家传送列表 / 请求菜单 ====================

    public static void openTPAPlayerMenu(ServerPlayer player, int page) {
        MinecraftServer server = player.level().getServer();
        List<ServerPlayer> targets = new ArrayList<>();
        for (ServerPlayer online : server.getPlayerList().getPlayers()) {
            if (!online.getUUID().equals(player.getUUID())) {
                targets.add(online);
            }
        }
        targets.sort(Comparator.comparing(p -> p.getName().getString(), String.CASE_INSENSITIVE_ORDER));

        MenuBuilder b = new MenuBuilder();
        if (targets.isEmpty()) {
            b.put(4, named(Items.PAPER, text("menu.tpatools.tpa.no_players", "No other players online.")));
            b.put(26, closeItem(), closeAction());
            b.open(player, text("menu.tpatools.chest.title.tpa_players", "Teleport to a Player"));
            return;
        }

        int perPage = 18;
        int totalPages = Math.max(1, (targets.size() + perPage - 1) / perPage);
        int current = Math.max(0, Math.min(page, totalPages - 1));
        for (int i = 0; i < perPage && current * perPage + i < targets.size(); i++) {
            ServerPlayer target = targets.get(current * perPage + i);
            String name = target.getName().getString();
            b.put(i, playerHead(target, Component.literal(name).withStyle(ChatFormatting.AQUA),
                            text("menu.tpatools.chest.hover.left_click_tpa", "Left click: Request to teleport to this player"),
                            text("menu.tpatools.chest.hover.right_click_tpahere", "Right click: Ask this player to teleport to you")),
                    (p, button, clickType) -> {
                        if (button == 1) {
                            runCommand(p, "tpahere " + name);
                        } else {
                            runCommand(p, "tpa " + name);
                        }
                    });
        }

        if (current > 0) {
            b.put(18, named(Items.ARROW, text("menu.tpatools.home.button.previouspage", "[Previous Page]"),
                            text("menu.tpatools.home.hover.previouspage", "Click to go to the previous page")),
                    open(p -> openTPAPlayerMenu(p, current - 1)));
        }
        if (totalPages > 1) {
            b.put(21, named(Items.PAPER, text("menu.tpatools.chest.button.page", "Page %s/%s", current + 1, totalPages)));
        }
        if (current + 1 < totalPages) {
            b.put(24, named(Items.ARROW, text("menu.tpatools.home.button.nextpage", "[Next Page]"),
                            text("menu.tpatools.home.hover.nextpage", "Click to go to the next page")),
                    open(p -> openTPAPlayerMenu(p, current + 1)));
        }
        b.put(22, named(Items.BELL, text("menu.tpatools.tpa.button.requests", "[TPA Requests]"),
                        text("menu.tpatools.tpa.hover.requests", "Click to view TPA requests")),
                open(p -> openTPAMenu(p, 0)));
        b.put(26, closeItem(), closeAction());
        b.open(player, text("menu.tpatools.chest.title.tpa_players", "Teleport to a Player"));
    }

    public static void openInvitesMenu(ServerPlayer player, int page) {
        List<HomeHandler.InviteRequest> invites = HomeHandler.getPendingInvites(player);
        MenuBuilder b = new MenuBuilder();
        if (invites.isEmpty()) {
            b.put(4, named(Items.PAPER, text("menu.tpatools.home.invite_empty", "No pending home invitations.")));
            b.put(22, backItem(), open(ChestMenus::openHomeMenu));
            b.put(26, closeItem(), closeAction());
            b.open(player, text("menu.tpatools.chest.title.hominvites", "Home Invite Requests"));
            return;
        }

        int perPage = 18;
        int totalPages = Math.max(1, (invites.size() + perPage - 1) / perPage);
        int current = Math.max(0, Math.min(page, totalPages - 1));
        MinecraftServer server = player.level().getServer();
        for (int i = 0; i < perPage && current * perPage + i < invites.size(); i++) {
            HomeHandler.InviteRequest invite = invites.get(current * perPage + i);
            Component info = text("command.tpatools.home.invite.receive_info",
                    "%s invites you to visit their home '%s'.", invite.senderName, invite.homeName);
            Component name = Component.literal(invite.senderName).withStyle(ChatFormatting.AQUA);
            Component left = text("menu.tpatools.chest.hover.left_click_accept", "Left click: Accept");
            Component right = text("menu.tpatools.chest.hover.right_click_deny", "Right click: Deny");
            ServerPlayer online = server.getPlayerList().getPlayer(invite.senderUUID);
            ItemStack head = online != null
                    ? playerHead(online, name, info, left, right)
                    : playerHeadByName(invite.senderName, name, info, left, right);
            b.put(i, head, (p, button, clickType) -> {
                if (button == 1) {
                    runCommand(p, "home invite deny " + invite.senderName);
                } else {
                    runCommand(p, "home invite accept " + invite.senderName);
                }
            });
        }
        addListPageButtons(b, current, totalPages,
                p -> openInvitesMenu(p, current - 1),
                p -> openInvitesMenu(p, current + 1),
                ChestMenus::openHomeMenu);
        b.open(player, text("menu.tpatools.chest.title.hominvites", "Home Invite Requests"));
    }

    // ==================== 拦截点击的箱子菜单 ====================

    public static final class ActionMenu extends ChestMenu {
        private final ServerPlayer owner;
        private final Map<Integer, MenuAction> actions;

        private ActionMenu(int containerId, Inventory inventory, ServerPlayer owner,
                           SimpleContainer container, Map<Integer, MenuAction> actions) {
            super(MenuType.GENERIC_9x3, containerId, inventory, container, 3);
            this.owner = owner;
            this.actions = actions;
        }

        @Override
        public void clicked(int slotId, int button, ContainerInput clickType, Player player) {
            if (!(player instanceof ServerPlayer serverPlayer)
                    || !serverPlayer.getUUID().equals(owner.getUUID())) {
                return;
            }
            // 无论点到什么，都先把服务端真实内容同步回去，抵消客户端本地的物品移动预测
            serverPlayer.connection.send(new ClientboundContainerSetContentPacket(
                    this.containerId, this.incrementStateId(), this.getItems(), this.getCarried()));

            MenuAction action = slotId >= 0 ? actions.get(slotId) : null;
            if (action != null) {
                serverPlayer.level().getServer().execute(() -> {
                    if (serverPlayer.containerMenu == this) {
                        serverPlayer.closeContainer();
                    }
                    action.run(serverPlayer, button, clickType);
                });
            }
        }

        @Override
        public ItemStack quickMoveStack(Player player, int index) {
            return ItemStack.EMPTY;
        }

        @Override
        public boolean stillValid(Player player) {
            return player instanceof ServerPlayer serverPlayer
                    && serverPlayer.getUUID().equals(owner.getUUID())
                    && serverPlayer.isAlive();
        }
    }
}
