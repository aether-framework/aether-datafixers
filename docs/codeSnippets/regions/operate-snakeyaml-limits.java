LoaderOptions limits = new LoaderOptions();
limits.setCodePointLimit(100_000);
limits.setNestingDepthLimit(20);
limits.setMaxAliasesForCollections(0);
limits.setAllowDuplicateKeys(false);
Yaml yaml = new Yaml(new SafeConstructor(limits));
