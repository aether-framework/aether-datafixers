static final Affine<Settings, Settings, Integer, Integer> WINDOW_WIDTH =
        Affine.fromLens(WINDOW).compose(Affine.fromLens(WIDTH));
