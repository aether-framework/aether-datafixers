public final class RenameAccountMail extends SchemaDataFix {

    public RenameAccountMail(SchemaRegistry schemas) {
        super("rename-account-mail",
                new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema input, Schema output) {
        return Rules.transformField(GsonOps.INSTANCE, "accounts",
                accounts -> renameMail(accounts));
    }

    private static <T> Dynamic<T> renameMail(Dynamic<T> accounts) {
        return accounts.asListStream()
                .map(entries -> accounts.createList(
                        entries.map(RenameAccountMail::rename)))
                .result()
                .orElse(accounts); // not a list: leave it alone
    }

    private static <T> Dynamic<T> rename(Dynamic<T> account) {
        Dynamic<T> mail = account.get("mail");
        return mail == null
                ? account
                : account.remove("mail").set("email", mail);
    }
}
