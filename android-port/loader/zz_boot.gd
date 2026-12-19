extends Node
## حاضن اللعبة (boot loader) — يعمل داخل مشروع Godot صغير على الأندرويد،
## يحمّل حزمة اللعبة الأصلية game.pck ثم يعيد تسجيل ما لا يُطبَّق تلقائيًا
## من الـ pack (autoloads + input map) ويفتح المشهد الرئيسي.
##
## لا تعدّل هذا الملف إلا إذا كنت تعرف ما تفعل؛ اسمه يبدأ بـ zz_ حتى لا
## يتعارض مع أي ملف داخل الحزمة.

const PACK_PATH := "res://game.pck"

var _fail_label: Label


func _ready() -> void:
	print("[porter] تحميل الحزمة: ", PACK_PATH)
	if not ProjectSettings.load_resource_pack(PACK_PATH, true):
		_fail("تعذّر تحميل game.pck — تأكد أن الحزمة غير مشفّرة وأن اسم الملف صحيح.")
		return

	var cfg := ConfigFile.new()
	if cfg.load("res://project.godot") != OK:
		_fail("لا يوجد project.godot داخل الحزمة — استخرج الحزمة أولًا وتأكد من صحتها.")
		return

	_apply_input_map(cfg)
	_apply_autoloads(cfg)

	var main_scene := str(cfg.get_value("application", "run/main_scene", ""))
	if main_scene.is_empty():
		_fail("المفتاح application/run/main_scene غير موجود في project.godot داخل الحزمة.")
		return

	print("[porter] فتح المشهد الرئيسي: ", main_scene)
	var err := get_tree().change_scene_to_file(main_scene)
	if err != OK:
		_fail("فشل فتح المشهد %s (رمز الخطأ %d)." % [main_scene, err])


func _apply_input_map(cfg: ConfigFile) -> void:
	if not cfg.has_section("input"):
		return
	var count := 0
	for action in cfg.get_section_keys("input"):
		var data: Variant = cfg.get_value("input", action)
		if typeof(data) != TYPE_DICTIONARY:
			continue
		var deadzone := float(data.get("deadzone", 0.5))
		if InputMap.has_action(action):
			InputMap.erase_action(action)
		InputMap.add_action(action, deadzone)
		for ev in data.get("events", []):
			if ev is InputEvent:
				InputMap.action_add_event(action, ev)
				count += 1
	print("[porter] إجراءات إدخال: %d حدثًا" % count)


func _apply_autoloads(cfg: ConfigFile) -> void:
	if not cfg.has_section("autoload"):
		return
	for autoload_name in cfg.get_section_keys("autoload"):
		var raw := str(cfg.get_value("autoload", autoload_name))
		var enabled := raw.begins_with("*")
		var path := raw.substr(1) if enabled else raw
		if not enabled:
			continue
		if get_tree().root.has_node(NodePath(autoload_name)):
			continue
		var res := load(path)
		var node: Node = null
		if res is Script:
			node = (res as Script).new()
		elif res is PackedScene:
			node = (res as PackedScene).instantiate()
		if node == null:
			push_warning("[porter] تعذّر تحميل autoload: %s (%s)" % [autoload_name, path])
			continue
		node.name = autoload_name
		get_tree().root.add_child(node)
		print("[porter] autoload: ", autoload_name)


func _fail(message: String) -> void:
	push_error("[porter] " + message)
	printerr("[porter] " + message)
	_fail_label = Label.new()
	_fail_label.text = "لم تُشغَّل اللعبة.\n\n" + message
	_fail_label.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	_fail_label.vertical_alignment = VERTICAL_ALIGNMENT_CENTER
	_fail_label.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	_fail_label.add_theme_font_size_override("font_size", 28)
	var layer := CanvasLayer.new()
	layer.add_child(_fail_label)
	add_child(layer)
