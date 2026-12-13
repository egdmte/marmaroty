# Marmarotay branding sources

The user's own designs (Figma exports, 2026-10-30). Android icon resources are generated from these.

- `marmarotay_icon_tile.svg`: the app icon (100×100 tile, radial glow from below, monoline M arch with a
  white→grey stroke). The foot is raised 0.329 units from the export so its bottom edge lines up with the
  two legs at y 70.801.
- `marmarotay_mark.svg`: the mark alone (56×44), with the same foot alignment.

Generated from them: `app/src/main/res/drawable/ic_launcher_background.xml`, `ic_launcher_foreground.xml`,
`ic_launcher_monochrome.xml`, the legacy `mipmap-*/ic_launcher(.round).png` and `app/src/main/ic_launcher-playstore.png`
(see PROJECT_LOG.md, 2026-10-30).
