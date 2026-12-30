# Resource Tracker

Resource Tracker is a client-side Minecraft Fabric mod for tracking item collection progress on the HUD. It is built for survival projects where you need exact targets across many resources.

## Features

- Counts items in your inventory, including the contents of carried shulker boxes and bundles. Nearby chests are excluded.
- Supports multiple per-world and per-server tracking lists.
- Lets you edit target counts, HUD position, scale, columns, colors, and icons.
- Shows each goal on one HUD row with a full-size item icon, progress bar and count. Automatic layout keeps one column when it fits. You can also choose one to five columns.
- Uses the same HUD rendering in game, in the live editor preview, and while dragging lists into position.
- Switches the editor and HUD together between **Targets** and **What to gather**. Search accepts translated names and item IDs.
- Stores lists as editable `.txt` files under the Minecraft config folder.
- Imports `.litematic` schematics, Litematica material-list JSON, and Resource Tracker TXT through a file browser and explicit preview.
- Calculates linked raw materials using vanilla crafting, stonecutting, cooking, and smithing upgrade recipes, with recipe/ingredient choices and shared inventory accounting.
- Supports persistent manual completion, pinned HUD rows, completed-row filtering, remaining-count sorting, row limits, and item/stack/decimal-stack/shulker units.
- Quickly adds a hovered inventory/container item with a configurable key (K by default), quantity confirmation, and list selection.
- Announces resource/list completion with optional sound and volume settings, without repeating notifications on every update.
- Provides session undo for resource edits, removal, clearing, recipe choices, and deleted lists.
- Captures placement materials from an inclusive cuboid selected by commands or a configurable key, with a live colored outline and an editable list draft.
- Replaces a list resource without re-entering its quantity; replacing with an existing resource combines their targets.

## Supported profiles

The universal JAR targets Minecraft 1.21.0 through 1.21.11, plus 26.1, 26.2,
26.3, 26.4, and 26.4.1. The 1.21.x payloads use Java 21; 26.1, 26.2, 26.3,
26.4, and 26.4.1 use Java 25.
Install both JDKs to build the universal JAR.

It contains one compiled payload per Minecraft version and selects it at startup.

- Minecraft 1.21.0, Java 21
- Minecraft 1.21.1, Java 21
- Minecraft 1.21.2, Java 21
- Minecraft 1.21.3, Java 21
- Minecraft 1.21.4, Java 21
- Minecraft 1.21.5, Java 21
- Minecraft 1.21.6, Java 21
- Minecraft 1.21.7, Java 21
- Minecraft 1.21.8, Java 21
- Minecraft 1.21.9, Java 21
- Minecraft 1.21.10, Java 21
- Minecraft 1.21.11, Java 21
- Minecraft 26.1, Java 25
- Minecraft 26.2, Java 25
- Minecraft 26.3, Java 25
- Minecraft 26.4, Java 25
- Minecraft 26.4.1, Java 25

## Usage

1. Press **M** by default to open the tracker menu.
2. Click **Create list** and choose **Empty list**, **From a file…**, or **From an area…**. Area capture returns to the world with instructions using your current key binding.
3. Open a list and choose **Resources → Add**. Search by name or item ID and use **↑** and **↓** to select a result. **Enter** adds one new item or opens an existing target. Use **Quantity…** or **Shift+Enter** to set the exact target. The catalog keeps your search and page until you choose **Done adding**.
4. Select a resource to edit its target, mark it collected, pin it, replace it or remove it. Press **Enter** to apply a new count or **Esc** to discard the pending edit. On small windows, details replace the table until you return. **HUD** groups controls into **Content**, **Appearance**, and **Position**. Wide windows show a live preview alongside controls. Narrow windows open it separately. Preview zoom (**100% / 200% / 300%**) is independent of the saved HUD scale. The color picker keeps presets, RGB HEX, opacity, and expandable exact RGBA channels. Changes are saved when you leave the editor.
5. Click **Place HUD** and drag visible lists into place. The preview shows the drop coordinates and warns when the list overlaps the crosshair or hotbar. HUD cards stay inside the screen when counts, completion, icons, or window dimensions change. A card at the right edge shifts left as it widens. Cards larger than the window temporarily fit within it without changing the saved position or scale. Toggle a list's eye icon to show or hide it. Use its **…** menu to delete it with confirmation.
6. **Settings** contains **New lists**, **Notifications**, **Keys**, and **Files and recovery**. New-list defaults include their colors and affect only lists created afterwards. The overview's **Files** link opens the same file page for folders, reload, deleted-list recovery, and configuration recovery.
7. Use **Create list → From a file…** to browse a schematic or list, inspect its read-only material draft, then create a new list. **Another file** returns to the browser without losing its directory or search. **Notes** shows import limitations. Litematica JSON uses `Total`; its multiplier is already included. Native schematics use all regions and block placement materials, without checking the current world, container contents, entities, or decorative NBT. Unsupported states and invalid quantities block import instead of creating incomplete totals.
8. Choose **What to gather** above search to show the ingredients still missing on the HUD and in the editor. For example, four hoppers need four chests and twenty iron ingots. With two chests, eight mixed planks and thirteen ingots in your inventory, you need eight more planks and seven more ingots. **Enough materials** means you can craft the finished items. Choose **Targets** to return to the original goals.
   - Click a material to see how much you have, what still needs it and which ingredients or recipes you can choose. **List actions → Recipes** also works when no rows are missing.
   - The planner compares whole crafting and stonecutting batches that use the same material. It credits furnace inputs on hand and excludes fuel and workstations. **List actions → Calculation rules** lets you show inputs such as raw iron in place of missing ingots and choose a separate rule for stone.
   - The mod reads vanilla recipes for your game version. Server datapacks can differ. Items without a supported recipe, including special recipes that depend on item components, are tracked as finished goods.
9. Switch **Collected manually** on for a target or open **List actions → Material marks** in the raw view to mark or pin materials. Marks survive moving items out of inventory and restarting the game. They do not supply ingredients for crafting. Increasing a row's requirement clears its mark.
10. Hover an item in an inventory or container and press **K** to add it to a tracking list. Check the destination, quantity and resulting target before confirming. The preview flags hidden lists and manual marks that will be cleared. Find all mod bindings under **Controls → Key Binds → Resource Tracker**.
11. Use **Undo action** or **Ctrl+Z** in the editor to reverse recent resource edits. **Restore list** in the overview restores a recently deleted list. History lasts for the current world/server session and is cleared when lists are reloaded.
12. Configure resource/list completion messages, sound, and volume in **Settings → Notifications**. Messages also work when the global HUD is hidden; opening a world with completed lists stays quiet.
13. Aim at a block and press **B** to set the first area corner. Aim at the opposite corner while the colored outline follows your view, then press **B** again. Alternatively, use `/rtarea pos1 x y z` and `/rtarea pos2 x y z`; omitting coordinates uses the aimed block within 128 blocks. Both corner blocks are included. `/rtarea cancel` cancels selection or counting. The limit is 2,000,000 blocks including air, and all selected chunks must be loaded on the client. Counting is spread across ticks; it captures the world as scanned, so avoid changing the area during capture.
14. In the area draft, enter a list name and select a material to replace it with the same quantity or remove it using its detail panel. **Create list** saves the result; **Cancel** discards the draft. Air and duplicate door/bed halves are excluded. Unsupported blocks are reported in **Details** and on hover; containers' contents, entities, and decorative block-entity data are not counted. In the normal list editor, select a resource and click **Replace item**. The preview shows the combined count if the replacement is already in the list. Quantities above the limit are rejected. A changed material starts with a fresh collected annotation, and the editor's **Undo action** reverses the replacement.
15. Open **List actions → Copies** in the area draft to preview the total, then press **Apply multiplier** to prepare materials for several identical builds. Counts always derive from one copy. Changing ×3 to ×2 produces two copies. Replacements and removals work with this factor. **Create list** saves the displayed totals. Invalid values and quantity overflow are rejected. **Undo action** or **Ctrl+Z** reverses draft deletion, replacement, wood-family replacement, and applied multiplier changes. Cancelling discards the draft and its history.
16. Use **List actions → Replace wood in this list** in the area draft or ordinary list editor to replace all matching wooden shapes, such as oak planks, stairs, slabs, and doors with spruce equivalents, preserving quantities. Review the source/destination families and preview, then apply once. Logs, stripped wood, signs, fences, boats, and other available counterparts are supported. Shapes without a counterpart stay unchanged and are shown in the preview. Existing destination rows merge; quantity overflow rejects the entire operation. The full group replacement is one undo step, and ordinary editor changes save on close.
17. In **HUD → Content**, choose **Units** to switch between item counts, full stacks plus leftover items, decimal stacks, and shulkers. For a stack size of 64, 272 items display as `272`, `4 st. 16 items`, or `4.25 st.`. Decimal stacks always round up to hundredths (`273` → `4.27 st.`) so the displayed requirement never understates what you need. Each item's actual maximum stack size is used. The format applies to HUD counts, the live preview, and raw materials, and is saved per list when the editor closes.
18. Open **What to gather → List actions → Calculation rules → Wood in recipes** to pick a wood type for interchangeable ingredients. **Automatic** mixes suitable types for recipes such as chests. Oak stairs still require oak. A choice for an individual recipe takes priority over the list-wide rule. **Undo action** restores the previous choice.

The stock grey/white HUD palette is upgraded to the olive theme when lists or settings are loaded. Custom palettes retain their saved colors and alpha. Turning item icons off switches to compact rows with names on the left and counts on the right; automatic and fixed column layouts remain available.

Interface icons use a shared 16×16 pixel grid. Their editable SVG sources are in `src/main/resources/assets/resourcetracker/textures/gui/icons/svg/`; Minecraft uses the exported PNG atlas. Check marks have two separately drawn variants: 16×16 for buttons and already-added items in the item chooser, and 6×6 for completed goals beside text in the editor, raw materials, and HUD. Selected choices also use the PNG check rather than a font glyph.

## Languages

Resource Tracker follows Minecraft's selected language (**Options → Language**). Its complete interface is available in English, Russian, Simplified Chinese, Hindi, Spanish, Arabic, French, Bengali, Brazilian Portuguese, Indonesian, Urdu, and German.

The mod registers Bengali (`bn_bd`) and Urdu (`ur_pk`) in the native language menu. These translations cover Resource Tracker; vanilla item names and game menus use the installed Minecraft language assets, with Minecraft's normal English fallback where unavailable. Arabic and Urdu use right-to-left text rendering. Commands, item identifiers, and exact target quantities keep their original format.

## Building

Build the universal JAR:

```powershell
.\gradlew.bat '-PprofileBuild=build-universal.gradle' :universal:universalJar
```

The JAR is written to `gradle-projects/universal/build/libs/`.

Default compile target is Minecraft 1.21.11:

```powershell
.\gradlew.bat compileJava
```

Run the dependency-free regression suite (including actual Minecraft registry and block-state conversion checks):

```powershell
.\gradlew.bat test compileJava
```

Compile a specific profile:

```powershell
.\gradlew.bat "-PprofileBuild=build-mc1.21.0.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc1.21.1.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc1.21.2.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc1.21.3.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc1.21.4.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc1.21.5.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc1.21.6.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc1.21.7.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc1.21.8.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc1.21.9.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc1.21.10.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc1.21.11.gradle" compileJava
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-25.0.3.9-hotspot"
.\gradlew.bat "-PprofileBuild=build-mc26.1.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc26.2.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc26.3.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc26.4.gradle" compileJava
.\gradlew.bat "-PprofileBuild=build-mc26.4.1.gradle" compileJava
```

The historical grouped selectors remain aliases to their upper exact target:
`build-mc1.21.0-1.21.4.gradle` selects 1.21.4,
`build-mc1.21.6-1.21.8.gradle` selects 1.21.8, and
`build-mc1.21.9-1.21.11.gradle` selects 1.21.11.

## License

MIT. See [LICENSE](LICENSE).

Copyright (c) 2026 vocheat
