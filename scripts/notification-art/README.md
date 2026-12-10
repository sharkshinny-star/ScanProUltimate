# Drink-water notice pictures

`water_scene.py` renders the photos on the drink-water reminders (a glass of water with ice and condensation, lit
for the time of day) with Blender's Python module. Rendered once on a desktop; the app only carries the results in
`app/src/main/res/drawable-nodpi/notify_water_*.webp`. Not part of the build.

```bash
python3 -m venv bl && bl/bin/pip install bpy
bl/bin/python water_scene.py -- midday banner "$PWD/banner_midday.png" 160
bl/bin/python water_scene.py -- midday icon "$PWD/icon_midday.png" 160
```

Times of day: `morning`, `midday`, `later`, `last`. The banner is resized to 800 x 400 and the icon to 256 x 256, both
saved as WebP (ImageMagick `convert ... -quality 80`).
