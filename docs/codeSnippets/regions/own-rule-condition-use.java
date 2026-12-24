private static final TypeRewriteRule RENAME_AND_COUNT = Rules.seq(
        ListRules.requireList(OPS, "accounts"),
        ListRules.renameInEntries(OPS, "accounts", "mail", "email"),
        Rules.renameField(OPS, "count", "accountCount"));
