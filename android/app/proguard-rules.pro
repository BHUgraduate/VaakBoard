# The core loads its dictionaries with ClassLoader.getResourceAsStream; resources are not code, nothing to keep.
-keep class app.vaakboard.VaakBoardService { *; }
