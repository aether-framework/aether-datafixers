private static final TypeRewriteRule MOVE_BACKGROUND = Rules.seq(
        ColorRules.requireText(OPS, "background"),
        ColorRules.addHash(OPS, "background"),
        Rules.renameField(OPS, "background", "backgroundColor"));
