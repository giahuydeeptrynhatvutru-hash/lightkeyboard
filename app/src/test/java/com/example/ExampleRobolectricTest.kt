package com.example

import android.content.Context
import android.graphics.Color
import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("LightKeyboard", appName)
    assertEquals("Tiếng Việt (Việt Nam) (QWERTY)", context.getString(R.string.subtype_vi_vn))
    KeyboardFeedbackManager.previewHaptic(context, 75)
  }

  @Test
  fun `launch MainActivity through resume and splash without crash`() {
    val controller = Robolectric.buildActivity(MainActivity::class.java)
    val activity = controller.create().start().resume().visible().get()
    assertNotNull(activity)
    ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
  }

  @Test
  fun `start KeyboardService with custom typography and dedicated emoji key`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    KeyboardPrefs.setDedicatedEmojiKey(ctx, true)
    KeyboardPrefs.setKeyFontFamily(ctx, "sans_medium")
    KeyboardPrefs.setKeyFontSizeSp(ctx, 21)
    KeyboardPrefs.setKeyCornerRadiusDp(ctx, 14)

    val controller = Robolectric.buildService(KeyboardService::class.java)
    val service = controller.create().get()
    val view = service.onCreateInputView()
    assertNotNull(view)
    service.onStartInput(EditorInfo(), false)
    service.onStartInputView(EditorInfo(), false)
    service.onToggleViEn()
    service.onToggleNumberRow()
    service.onFinishInputView(true)
    service.onWindowHidden()
    controller.destroy()
  }

  @Test
  fun `custom theme store saves applies and deletes profile bundles`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    KeyboardPrefs.setCustomBgColor(ctx, Color.parseColor("#111827"))
    KeyboardPrefs.setCustomKeyColor(ctx, Color.parseColor("#1F2937"))
    KeyboardPrefs.setCustomAccentColor(ctx, Color.parseColor("#EC4899"))
    KeyboardPrefs.setKeyFontFamily(ctx, "serif")
    KeyboardPrefs.setKeyFontSizeSp(ctx, 20)
    KeyboardPrefs.setKeyCornerRadiusDp(ctx, 12)
    KeyboardPrefs.setKeyHeightDp(ctx, 54)
    KeyboardPrefs.setSoundPreset(ctx, "clicky")
    KeyboardPrefs.setKeyBordersEnabled(ctx, false)
    KeyboardPrefs.setBgBrightnessPct(ctx, 78)

    val saved = CustomThemeStore.saveCurrentAsProfile(ctx, "Neon Custom")
    assertEquals("Neon Custom", saved.name)
    assertEquals("serif", saved.fontFamily)
    assertEquals(20, saved.fontSizeSp)
    assertEquals(12, saved.cornerRadiusDp)
    assertEquals("clicky", saved.soundPreset)
    assertFalse(saved.keyBordersEnabled)
    assertEquals(78, saved.bgBrightnessPct)

    val listed = CustomThemeStore.list(ctx)
    assertTrue(listed.any { it.id == saved.id && it.name == "Neon Custom" })

    // Change prefs to defaults and then re-apply saved profile
    KeyboardPrefs.setThemePresetId(ctx, "gboard_light")
    KeyboardPrefs.setKeyFontFamily(ctx, "system")
    KeyboardPrefs.setKeyFontSizeSp(ctx, 18)
    KeyboardPrefs.setKeyBordersEnabled(ctx, true)
    KeyboardPrefs.setBgBrightnessPct(ctx, 50)
    assertTrue(CustomThemeStore.applyProfile(ctx, saved.id))

    assertEquals("serif", KeyboardPrefs.getKeyFontFamily(ctx))
    assertEquals(20, KeyboardPrefs.getKeyFontSizeSp(ctx))
    assertEquals(12, KeyboardPrefs.getKeyCornerRadiusDp(ctx))
    assertEquals(54, KeyboardPrefs.getKeyHeightDp(ctx))
    assertEquals("clicky", KeyboardPrefs.getSoundPreset(ctx))
    assertFalse(KeyboardPrefs.isKeyBordersEnabled(ctx))
    assertEquals(78, KeyboardPrefs.getBgBrightnessPct(ctx))

    val toggle = LightToggleView(ctx)
    toggle.setChecked(true, animate = false, notify = false)
    assertTrue(toggle.isChecked)

    val liveBanner = ThemePreviewWidget.LivePreviewBanner(ctx)
    liveBanner.bindCurrent()
    assertNotNull(liveBanner.rootFrame)

    CustomThemeStore.deleteProfile(ctx, saved.id)
    assertFalse(CustomThemeStore.list(ctx).any { it.id == saved.id })
  }

  @Test
  fun `typing intelligence handles autocap autocorrect next word and emoji`() {
    val normalEditor = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }
    val passwordEditor = EditorInfo().apply {
      inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
    }

    assertTrue(TypingIntelligenceEngine.shouldAutoCapitalize("", normalEditor))
    assertTrue(TypingIntelligenceEngine.shouldAutoCapitalize("Xin chào. ", normalEditor))
    assertFalse(TypingIntelligenceEngine.shouldAutoCapitalize("Xin chào", normalEditor))
    assertFalse(TypingIntelligenceEngine.shouldAutoCapitalize("", passwordEditor))

    val nextChips = TypingIntelligenceEngine.predictSuggestions(
      currentWord = "",
      previousWord = "cảm",
      isVietnamese = true,
      nextWordEnabled = true,
      emojiEnabled = true
    )
    assertTrue(nextChips.any { !it.isEmoji && it.text == "ơn" })

    val emojiChips = TypingIntelligenceEngine.predictSuggestions(
      currentWord = "vui",
      previousWord = "",
      isVietnamese = true,
      nextWordEnabled = true,
      emojiEnabled = true
    )
    assertTrue(emojiChips.any { it.isEmoji && it.text == "😄" })
  }

  @Test
  fun `keyboard feedback manager warms up and resolves fonts safely`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    KeyboardFeedbackManager.warmUp(ctx)
    for (opt in KeyboardFonts.options) {
      assertNotNull(KeyboardFonts.resolveTypeface(ctx, opt.id))
    }
  }

  @Test
  fun `parse legacy topic-tagged notebook json into flat source pool`() {
    val legacyJson = """
      {
        "topics": [
          {"id": "t1", "name": "Luật", "createdAt": 100},
          {"id": "t2", "name": "Toán", "createdAt": 200}
        ],
        "sources": [
          {
            "id": "s1",
            "topicId": "t1",
            "title": "NghiPhep.pdf",
            "type": "PDF",
            "originLabel": "2 trang",
            "extractedText": "Nội dung luật lao động",
            "selected": true,
            "addedAt": 300
          },
          {
            "id": "s2",
            "topicId": "t2",
            "title": "GiaiTich.txt",
            "type": "TXT",
            "originLabel": "Ghi chú",
            "extractedText": "Công thức tích phân",
            "selected": false,
            "addedAt": 400
          }
        ]
      }
    """.trimIndent()

    val snap = NotebookStore.parseSnapshotJson(legacyJson)
    assertEquals(2, snap.sources.size)
    assertEquals("NghiPhep.pdf", snap.sources[0].title)
    assertTrue(snap.sources[0].selected)
    assertEquals("GiaiTich.txt", snap.sources[1].title)
    assertFalse(snap.sources[1].selected)
  }

  @Test
  fun `hub grid order swaps cleanly and gemini and notebooklm are separated features`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    assertFalse("voice" in KeyboardPrefs.VALID_FEATURE_IDS)
    assertFalse("voice" in KeyboardPrefs.VALID_HUB_IDS)
    assertFalse("voice" in KeyboardPrefs.DEFAULT_TOOLBAR_ITEMS)
    assertTrue("ai" in KeyboardPrefs.VALID_FEATURE_IDS)
    assertTrue("notebook" in KeyboardPrefs.VALID_FEATURE_IDS)
    assertTrue("notebook" in KeyboardPrefs.VALID_HUB_IDS)
    assertEquals("Gemini", KeyboardFeaturePanels.descriptorFor("ai")?.toolbarLabel)
    assertEquals("NotebookLM", KeyboardFeaturePanels.descriptorFor("notebook")?.toolbarLabel)

    KeyboardPrefs.prefs(ctx).edit().putString(KeyboardPrefs.KEY_TOOLBAR_ITEMS, "emoji,voice,notebook,ai").apply()
    val filteredToolbar = KeyboardPrefs.getToolbarItems(ctx)
    assertEquals(listOf("emoji", "notebook", "ai"), filteredToolbar)

    val initialOrder = KeyboardPrefs.getHubOrder(ctx)
    val first = initialOrder[0]
    val second = initialOrder[3]
    assertTrue(KeyboardPrefs.swapHubItems(ctx, first, second))
    val swapped = KeyboardPrefs.getHubOrder(ctx)
    assertEquals(second, swapped[0])
    assertEquals(first, swapped[3])
    assertFalse(KeyboardPrefs.swapHubItems(ctx, first, first))
  }

  @Test
  fun `numeric OTP editor selects numpad and suppresses suggestions`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    KeyboardPrefs.setKeyHeightDp(ctx, KeyboardPrefs.MIN_KEY_HEIGHT_DP)

    val otpInfo = EditorInfo().apply {
      inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
    }
    assertTrue(TypingIntelligenceEngine.isNumericEditor(otpInfo))
    assertTrue(TypingIntelligenceEngine.shouldSuppressSuggestions(otpInfo))

    val textInfo = EditorInfo().apply {
      inputType = InputType.TYPE_CLASS_TEXT
    }
    assertFalse(TypingIntelligenceEngine.isNumericEditor(textInfo))
    assertFalse(TypingIntelligenceEngine.shouldSuppressSuggestions(textInfo))

    val chips = TypingIntelligenceEngine.predictSuggestions(
      currentWord = "s",
      previousWord = "",
      isVietnamese = true,
      nextWordEnabled = true,
      emojiEnabled = true
    )
    assertEquals(listOf("s", "sao", "sau"), chips.map { it.text })

    val controller = Robolectric.buildService(KeyboardService::class.java)
    val service = controller.create().get()
    service.onCreateInputView()
    service.onStartInput(otpInfo, false)
    service.onStartInputView(otpInfo, false)
    service.onOpenPanel(KeyboardFeaturePanels.PanelMode.HUB_GRID)
    controller.destroy()
  }

  @Test
  fun `unified multi-touch page dispatcher handles fast rollover in exact press order`() {
    val controller = Robolectric.buildService(KeyboardService::class.java)
    val service = controller.create().get()
    val root = service.onCreateInputView() as android.view.ViewGroup
    service.onStartInput(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)
    service.onStartInputView(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)

    // Measure and lay out root at 1080x800 so all keys have real bounds
    root.measure(
      android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
      android.view.View.MeasureSpec.makeMeasureSpec(800, android.view.View.MeasureSpec.EXACTLY)
    )
    root.layout(0, 0, root.measuredWidth, root.measuredHeight)

    // Switch to inline AI panel so taps route directly into aiBuffer without a host InputConnection
    service.onOpenPanel(KeyboardFeaturePanels.PanelMode.AI_CHAT)
    root.measure(
      android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
      android.view.View.MeasureSpec.makeMeasureSpec(1200, android.view.View.MeasureSpec.EXACTLY)
    )
    root.layout(0, 0, root.measuredWidth, root.measuredHeight)

    // Find pageAbcView (the visible child in keyboardDeckContainer)
    fun findFirstByDesc(v: android.view.View, desc: String): android.view.View? {
      if (v.contentDescription?.toString() == desc && v.width > 0) return v
      if (v is android.view.ViewGroup) {
        for (i in 0 until v.childCount) {
          findFirstByDesc(v.getChildAt(i), desc)?.let { return it }
        }
      }
      return null
    }

    val keyT = findFirstByDesc(root, "t")!!
    val keyO = findFirstByDesc(root, "o")!!
    val page = keyT.parent.parent as android.view.ViewGroup

    fun pageCoordsOf(key: android.view.View): Pair<Float, Float> {
      var x = key.width / 2f
      var y = key.height / 2f
      var cur: android.view.View? = key
      while (cur != null && cur !== page) {
        x += cur.left
        y += cur.top
        cur = cur.parent as? android.view.View
      }
      return x to y
    }

    val (tx, ty) = pageCoordsOf(keyT)
    val (ox, oy) = pageCoordsOf(keyO)

    // Pointer 0 presses 't' -> Pointer 1 presses 'o' BEFORE pointer 0 lifts -> Pointer 1 lifts BEFORE pointer 0
    val t0 = 1000L
    val downT = android.view.MotionEvent.obtain(t0, t0, android.view.MotionEvent.ACTION_DOWN, tx, ty, 0)
    page.dispatchTouchEvent(downT)

    val p0 = android.view.MotionEvent.PointerProperties().apply { id = 0 }
    val p1 = android.view.MotionEvent.PointerProperties().apply { id = 1 }
    val c0 = android.view.MotionEvent.PointerCoords().apply { x = tx; y = ty }
    val c1 = android.view.MotionEvent.PointerCoords().apply { x = ox; y = oy }

    val downO = android.view.MotionEvent.obtain(
      t0, t0 + 25,
      android.view.MotionEvent.ACTION_POINTER_DOWN or (1 shl android.view.MotionEvent.ACTION_POINTER_INDEX_SHIFT),
      2, arrayOf(p0, p1), arrayOf(c0, c1),
      0, 0, 1f, 1f, 0, 0, 0, 0
    )
    page.dispatchTouchEvent(downO)

    val upO = android.view.MotionEvent.obtain(
      t0, t0 + 40,
      android.view.MotionEvent.ACTION_POINTER_UP or (1 shl android.view.MotionEvent.ACTION_POINTER_INDEX_SHIFT),
      2, arrayOf(p0, p1), arrayOf(c0, c1),
      0, 0, 1f, 1f, 0, 0, 0, 0
    )
    page.dispatchTouchEvent(upO)

    val upT = android.view.MotionEvent.obtain(t0, t0 + 55, android.view.MotionEvent.ACTION_UP, tx, ty, 0)
    page.dispatchTouchEvent(upT)

    downT.recycle(); downO.recycle(); upO.recycle(); upT.recycle()

    // Read internal featurePanels.aiBuffer text via reflection to verify exact "To" / "to" order (autocap -> "To")
    val fpField = KeyboardService::class.java.getDeclaredField("featurePanels").apply { isAccessible = true }
    val fp = fpField.get(service) as KeyboardFeaturePanels
    assertEquals("to", fp.aiBuffer.fullText().lowercase())

    controller.destroy()
  }

  @Test
  fun `hub drawer renders scrollable 4-column grid with two-part tiles and destination links`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val controller = Robolectric.buildService(KeyboardService::class.java)
    val service = controller.create().get()
    service.onCreateInputView()
    service.onStartInput(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)
    service.onStartInputView(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)
    service.onOpenPanel(KeyboardFeaturePanels.PanelMode.HUB_GRID)

    val fpField = KeyboardService::class.java.getDeclaredField("featurePanels").apply { isAccessible = true }
    val fp = fpField.get(service) as KeyboardFeaturePanels
    val visibleTiles = fp.getHubVisibleTiles()
    assertTrue("theme" in visibleTiles)
    assertTrue("font" in visibleTiles)
    assertTrue("sound_haptic" in visibleTiles)
    assertTrue("font_size" in visibleTiles)
    assertTrue("settings" in visibleTiles)
    assertFalse("emoji" in visibleTiles) // pinned on default toolbar

    val themeTile = visibleTiles["theme"] as android.widget.LinearLayout
    assertTrue(themeTile.parent is android.widget.GridLayout)
    assertTrue(themeTile.parent.parent is android.widget.ScrollView)
    assertEquals(2, themeTile.childCount)
    assertTrue(themeTile.getChildAt(0) is android.widget.FrameLayout)
    val label = themeTile.getChildAt(1) as android.widget.TextView
    assertEquals("Chủ đề", label.text.toString())
    assertEquals(2, label.maxLines)

    controller.destroy()

    for (dest in listOf("theme", "font", "font_size", "sound_haptic", "settings")) {
      val intent = android.content.Intent(ctx, MainActivity::class.java).apply {
        putExtra(MainActivity.EXTRA_DESTINATION, dest)
      }
      val actController = Robolectric.buildActivity(MainActivity::class.java, intent)
      val activity = actController.create().start().resume().get()
      assertNotNull(activity)
      ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
      actController.destroy()
    }
  }

  @Test
  fun `hub drag controller performs live insert-and-shift reorder across slots`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    KeyboardPrefs.setToolbarItems(ctx, KeyboardPrefs.DEFAULT_TOOLBAR_ITEMS)
    KeyboardPrefs.setHubOrder(ctx, KeyboardPrefs.DEFAULT_HUB_ORDER)

    val controller = Robolectric.buildService(KeyboardService::class.java)
    val service = controller.create().get()
    val root = service.onCreateInputView() as android.view.ViewGroup
    service.onStartInput(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)
    service.onStartInputView(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)
    service.onOpenPanel(KeyboardFeaturePanels.PanelMode.HUB_GRID)

    root.measure(
      android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
      android.view.View.MeasureSpec.makeMeasureSpec(900, android.view.View.MeasureSpec.EXACTLY)
    )
    root.layout(0, 0, root.measuredWidth, root.measuredHeight)

    val fpField = KeyboardService::class.java.getDeclaredField("featurePanels").apply { isAccessible = true }
    val fp = fpField.get(service) as KeyboardFeaturePanels
    val dcField = KeyboardService::class.java.getDeclaredField("dragController").apply { isAccessible = true }
    val dc = dcField.get(service) as KeyboardDragController

    val visibleTiles = fp.getHubVisibleTiles()
    val initialOrder = visibleTiles.keys.toList()
    assertTrue(initialOrder.size >= 5)

    val draggedId = initialOrder[1] // e.g., "font"
    val targetId = initialOrder[3]  // e.g., "vi_en"
    val draggedTile = visibleTiles[draggedId]!!
    val targetTile = visibleTiles[targetId]!!

    fun rootCenterOf(v: android.view.View): Pair<Float, Float> {
      var x = v.width / 2f
      var y = v.height / 2f
      var cur: android.view.View? = v
      while (cur != null && cur !== root) {
        x += cur.left - cur.scrollX
        y += cur.top - cur.scrollY
        cur = cur.parent as? android.view.View
      }
      return x to y
    }

    val (sx, sy) = rootCenterOf(draggedTile)
    val (tx, ty) = rootCenterOf(targetTile)

    dc.startDrag(
      featureId = draggedId,
      fromToolbarIndex = -1,
      rawX = sx,
      rawY = sy,
      sourceView = draggedTile
    )
    assertTrue(dc.isDragging())

    dc.updateDrag(rawX = tx, rawY = ty)
    dc.endDrag(rawX = tx, rawY = ty)
    assertFalse(dc.isDragging())

    val updatedVisible = fp.getHubVisibleTiles().keys.toList()
    // Insert-and-shift: index 2 & 3 shifted left by 1, draggedId landed at index 3
    assertEquals(initialOrder[0], updatedVisible[0])
    assertEquals(initialOrder[2], updatedVisible[1])
    assertEquals(initialOrder[3], updatedVisible[2])
    assertEquals(draggedId, updatedVisible[3])

    controller.destroy()
  }

  @Test
  fun `ai chat store persists conversations renames regenerates and handles pending attachments`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    AiChatStore.loadAll(ctx).forEach { AiChatStore.deleteConversation(ctx, it.id) }
    AiChatStore.clearPendingAttachments(ctx)

    val c1 = AiChatStore.createNewConversation(ctx)
    assertEquals("Cuộc trò chuyện mới", c1.title)

    val u1 = AiChatMessage(role = "user", text = "Viết email xin nghỉ phép lịch sự giúp tôi nhé")
    val afterUser = AiChatStore.appendMessage(ctx, c1.id, u1)
    assertEquals("Viết email xin nghỉ phép lịch sự giúp tôi nhé", afterUser.title)

    val m1 = AiChatMessage(role = "model", text = "Chào anh/chị, tôi xin phép nghỉ làm hôm nay.")
    val afterModel = AiChatStore.appendMessage(ctx, c1.id, m1)
    assertEquals(2, afterModel.messages.size)

    val renamed = AiChatStore.renameConversation(ctx, c1.id, "Email nghỉ phép")!!
    assertEquals("Email nghỉ phép", renamed.title)
    assertTrue(renamed.isCustomTitle)

    val regenPrep = AiChatStore.prepareRegenerateReply(ctx, c1.id, m1.id)!!
    assertEquals(1, regenPrep.first.messages.size)
    assertEquals(u1.text, regenPrep.second.text)

    val pending = AiAttachmentData(
      kind = AiAttachmentKind.CLIPBOARD,
      label = "Đoạn văn mẫu",
      mimeType = "text/plain",
      textContent = "Đoạn văn mẫu chi tiết"
    )
    AiChatStore.addPendingAttachment(ctx, pending)
    assertEquals(1, AiChatStore.getPendingAttachments(ctx).size)
    AiChatStore.removePendingAttachment(ctx, pending.id)
    assertTrue(AiChatStore.getPendingAttachments(ctx).isEmpty())

    AiChatStore.deleteConversation(ctx, c1.id)
    assertNull(AiChatStore.getConversation(ctx, c1.id))
  }

  @Test
  fun `gemini keyboard panel adheres to layout constraints subviews and inline settings`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    AiChatStore.loadAll(ctx).forEach { AiChatStore.deleteConversation(ctx, it.id) }
    val c = AiChatStore.createNewConversation(ctx)
    AiChatStore.appendMessage(ctx, c.id, AiChatMessage(role = "user", text = "Xin chào"))
    AiChatStore.appendMessage(ctx, c.id, AiChatMessage(role = "model", text = "Chào bạn!"))

    val controller = Robolectric.buildService(KeyboardService::class.java)
    val service = controller.create().get()
    val root = service.onCreateInputView() as android.view.ViewGroup
    service.onStartInput(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)
    service.onStartInputView(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)

    service.onOpenPanel(KeyboardFeaturePanels.PanelMode.AI_CHAT)
    val fpField = KeyboardService::class.java.getDeclaredField("featurePanels").apply { isAccessible = true }
    val fp = fpField.get(service) as KeyboardFeaturePanels
    val aiPanel = fp.aiPanel

    fun collectTextsAndDescs(v: android.view.View, out: MutableList<String>) {
      if (v is android.widget.TextView && !v.text.isNullOrBlank()) {
        out.add(v.text.toString())
      }
      v.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let { out.add(it) }
      if (v is android.view.ViewGroup) {
        for (i in 0 until v.childCount) collectTextsAndDescs(v.getChildAt(i), out)
      }
    }

    val allStrings = mutableListOf<String>()
    collectTextsAndDescs(root, allStrings)

    // Excluded features and deprecated label must never appear
    val forbidden = listOf("Mở trong ứng dụng", "Hành động", "Suy luận", "Điều chỉnh", "Tổng hợp đoạn chat")
    for (term in forbidden) {
      assertFalse("Unexpected label '$term' found", allStrings.any { it.contains(term, ignoreCase = true) })
    }

    // Completed reply icon buttons (icon-only, no text captions) have contentDescriptions
    assertTrue("Chèn" in allStrings)
    assertTrue("Sao chép" in allStrings)
    assertTrue("Yêu cầu trả lời lại" in allStrings)

    // Header title has no surrounding pill background and does not navigate on tap
    val titleField = KeyboardAiPanel::class.java.getDeclaredField("headerTitlePill").apply { isAccessible = true }
    val headerTitle = titleField.get(aiPanel) as android.widget.TextView
    assertNull(headerTitle.background)
    assertFalse(headerTitle.isClickable)

    // Left-aligned '+' attachment tray has 3 compact icon-only buttons with zero visible text captions
    val plusTrayField = KeyboardAiPanel::class.java.getDeclaredField("plusTrayRow").apply { isAccessible = true }
    val plusTray = plusTrayField.get(aiPanel) as android.widget.LinearLayout
    assertEquals(3, plusTray.childCount)
    val trayDescs = (0 until plusTray.childCount).map { idx ->
      val child = plusTray.getChildAt(idx)
      assertTrue(child is android.widget.ImageButton)
      child.contentDescription?.toString()
    }
    assertEquals(listOf("Ảnh", "Tệp", "Clipboard"), trayDescs)

    // '+' new chat button hidden in CHAT, visible in OVERVIEW; left CHAT_MENU button switches to OVERVIEW ("Đoạn chat")
    val btnNewChatField = KeyboardAiPanel::class.java.getDeclaredField("btnNewChatHeader").apply { isAccessible = true }
    val btnNewChat = btnNewChatField.get(aiPanel) as android.view.View
    val btnBackField = KeyboardAiPanel::class.java.getDeclaredField("btnBackHeader").apply { isAccessible = true }
    val btnBack = btnBackField.get(aiPanel) as android.view.View
    assertEquals(android.view.View.GONE, btnNewChat.visibility)
    assertEquals("Đoạn chat", btnBack.contentDescription?.toString())

    btnBack.performClick()
    assertEquals(KeyboardAiPanel.SubView.OVERVIEW, aiPanel.currentSubView)
    assertEquals("Đoạn chat", headerTitle.text.toString())
    assertNull(headerTitle.background)
    assertEquals(android.view.View.VISIBLE, btnNewChat.visibility)
    assertEquals("Đóng Gemini", btnBack.contentDescription?.toString())

    // Clicking '<' in OVERVIEW closes Gemini top panel directly (reopening lands back in CHAT)
    btnBack.performClick()
    assertEquals(KeyboardFeaturePanels.PanelMode.NONE, service.getActiveTopPanel())
    service.onOpenPanel(KeyboardFeaturePanels.PanelMode.AI_CHAT)
    assertEquals(KeyboardAiPanel.SubView.CHAT, aiPanel.currentSubView)

    // Toolbar items are strictly icon-only (no side text labels)
    val toolbarRowField = KeyboardService::class.java.getDeclaredField("toolbarSlotsRow").apply { isAccessible = true }
    val toolbarRow = toolbarRowField.get(service) as android.widget.LinearLayout
    assertTrue(toolbarRow.childCount > 0)
    for (i in 0 until toolbarRow.childCount) {
      val slot = toolbarRow.getChildAt(i) as? android.view.ViewGroup ?: continue
      assertEquals(1, slot.childCount)
      assertTrue(slot.getChildAt(0) is android.widget.ImageView)
    }

    // Inline instructions typing inside Settings sub-view, active Gemini 3.x model validation, concise UI, and no view rebuild flicker on model tap
    aiPanel.switchSubView(KeyboardAiPanel.SubView.SETTINGS)
    val settingsStrings = mutableListOf<String>()
    val settingsScrollField = KeyboardAiPanel::class.java.getDeclaredField("settingsScroll").apply { isAccessible = true }
    val settingsScroll = settingsScrollField.get(aiPanel) as android.view.View
    collectTextsAndDescs(settingsScroll, settingsStrings)
    assertTrue("Hướng dẫn tuỳ chỉnh" in settingsStrings)
    assertFalse(settingsStrings.any { it.contains("chạm để gõ ngay", ignoreCase = true) })
    assertTrue("Xoá" in settingsStrings)
    assertTrue("Lưu" in settingsStrings)
    assertFalse("Xoá hướng dẫn" in settingsStrings)
    assertFalse("Lưu & Xong" in settingsStrings)

    val instBoxField = KeyboardAiPanel::class.java.getDeclaredField("instructionsBox").apply { isAccessible = true }
    val instBoxBefore = instBoxField.get(aiPanel)
    val modelRowsField = KeyboardAiPanel::class.java.getDeclaredField("settingsModelRows").apply { isAccessible = true }
    @Suppress("UNCHECKED_CAST")
    val modelRows = modelRowsField.get(aiPanel) as List<Any>
    assertTrue(modelRows.size >= 2)
    val rowField = modelRows[1].javaClass.getDeclaredField("row").apply { isAccessible = true }
    (rowField.get(modelRows[1]) as android.view.View).performClick()
    assertTrue(instBoxField.get(aiPanel) === instBoxBefore)

    KeyboardPrefs.setGeminiModel(ctx, "gemini-2.0-flash")
    assertEquals(KeyboardPrefs.DEFAULT_GEMINI_MODEL, KeyboardPrefs.getGeminiModel(ctx))
    KeyboardPrefs.setGeminiModel(ctx, "gemini-3.5-flash")
    assertEquals("gemini-3.5-flash", KeyboardPrefs.getGeminiModel(ctx))
    fp.bufferForTarget(KeyboardFeaturePanels.InputTarget.INLINE_AI_INSTRUCTIONS)?.setText("Trả lời súc tích")
    aiPanel.saveCustomInstructions()
    assertEquals("Trả lời súc tích", KeyboardPrefs.getAiCustomInstructions(ctx))

    // Height cap prevents full-screen expansion
    KeyboardPrefs.setAiHeightDp(ctx, 2000)
    assertTrue(KeyboardPrefs.getAiHeightDp(ctx) <= KeyboardPrefs.maxSafeAiHeightDp(ctx))

    // Separate NotebookLM panel opens independently
    service.onOpenPanel(KeyboardFeaturePanels.PanelMode.NOTEBOOK)
    assertEquals(KeyboardFeaturePanels.InputTarget.INLINE_NOTEBOOK.let { fp.bufferForTarget(it) }, fp.notebookHelper.promptBuffer)

    controller.destroy()
  }

  @Test
  fun `markdown tables latex symbols and transient gemini errors format cleanly`() {
    val d = '$'
    val sample = """
      | Đặc điểm | DC | AC |
      | :--- | :--- | :--- |
      | **Tần số** | ${d}0 \text{ Hz}$d | ${d}50 \text{ Hz}$d |
      | **Góc** | ${d}90^\circ$d | ${d}x^2 + H_2O = \Omega$d |
      | **Lượng giác** | (\sin x)' = \cos x | (\ln x)' = 1/x |
      ---
      ${d}e^x${d} và ${d}\int_a^b f(x) dx${d}
    """.trimIndent()
    val formatted = NotebookTextFormatter.formatForDisplay(sample, Color.CYAN).toString()
    assertFalse(formatted.contains(":---"))
    assertFalse(formatted.contains("\\text"))
    assertFalse(formatted.contains("\\sin"))
    assertFalse(formatted.contains("\\cos"))
    assertFalse(formatted.contains("\\ln"))
    assertFalse(formatted.contains("\\int"))
    assertTrue(formatted.contains("0 Hz"))
    assertTrue(formatted.contains("50 Hz"))
    assertTrue(formatted.contains("90°"))
    assertTrue(formatted.contains("x²"))
    assertTrue(formatted.contains("H₂O"))
    assertTrue(formatted.contains("Ω"))
    assertTrue(formatted.contains("sin x"))
    assertTrue(formatted.contains("cos x"))
    assertTrue(formatted.contains("ln x"))
    assertTrue(formatted.contains("∫"))
    assertFalse(formatted.contains("\u0004"))
    assertFalse(formatted.contains("\u0005"))
    assertFalse(formatted.contains("\u0006"))
    assertFalse(formatted.contains("ß"))

    val expFormatted = NotebookTextFormatter.formatForDisplay("(${d}e^x${d}, ${d}a^x${d})", Color.CYAN) as android.text.Spanned
    val supSpans = expFormatted.getSpans(0, expFormatted.length, android.text.style.SuperscriptSpan::class.java)
    assertTrue(supSpans.size >= 2)
    assertFalse(expFormatted.toString().contains("\u0004"))
    assertFalse(expFormatted.toString().contains("\u0006"))

    // Verify rich block parsing splits table, divider, and display fraction equation cleanly
    val richSample = """
      1. **Định nghĩa toán học**
      ${d}${d}f'(x_0) = \lim_{\Delta x \to 0} \frac{f(x_0 + \Delta x) - f(x_0)}{\Delta x}${d}${d}
      ---
      | Hàm sơ cấp | Đạo hàm |
      | :--- | :--- |
      | ${d}e^x${d} | ${d}e^x${d} |
    """.trimIndent()
    val blocks = NotebookTextFormatter.parseRichBlocks(richSample)
    assertTrue(blocks.any { it is NotebookTextFormatter.FormattedBlock.MathDisplayBlock })
    assertTrue(blocks.any { it is NotebookTextFormatter.FormattedBlock.DividerBlock })
    assertTrue(blocks.any { it is NotebookTextFormatter.FormattedBlock.TableBlock })

    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val hostCol = android.widget.LinearLayout(ctx)
    NotebookTextFormatter.renderFormattedReply(
      context = ctx,
      parent = hostCol,
      raw = richSample,
      textColor = Color.WHITE,
      secondaryColor = Color.GRAY,
      dividerColor = Color.DKGRAY,
      citationColor = Color.CYAN,
      isError = false,
      errorBgColor = Color.RED,
      errorTextColor = Color.WHITE
    )
    assertTrue(hostCol.childCount == 1)

    val friendly503 = GeminiClient.formatFriendlyError("HTTP 503: This model is currently experiencing high demand.")
    assertTrue(friendly503.contains("503") && friendly503.contains("quá tải", ignoreCase = true))
    val friendlyTimeout = GeminiClient.formatFriendlyError("SocketTimeoutException: Read timed out")
    assertTrue(friendlyTimeout.contains("quá thời gian", ignoreCase = true))
  }

  @Test
  fun `gemini exits back to clean chat view and gboard resize overlay updates geometry`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val controller = Robolectric.buildService(KeyboardService::class.java)
    val service = controller.create().get()
    service.onCreateInputView()
    service.onStartInput(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)
    service.onStartInputView(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)

    val fpField = KeyboardService::class.java.getDeclaredField("featurePanels").apply { isAccessible = true }
    val fp = fpField.get(service) as KeyboardFeaturePanels
    val aiPanel = fp.aiPanel
    val nbPanel = fp.notebookHelper

    // Verify Gemini and NotebookLM share exact identical bodyFrame height
    val aiBodyField = KeyboardAiPanel::class.java.getDeclaredField("bodyFrame").apply { isAccessible = true }
    val nbBodyField = KeyboardNotebookHelper::class.java.getDeclaredField("bodyFrame").apply { isAccessible = true }
    val aiBody = aiBodyField.get(aiPanel) as android.view.View
    val nbBody = nbBodyField.get(nbPanel) as android.view.View
    assertEquals(aiBody.layoutParams.height, nbBody.layoutParams.height)

    // Open Gemini, open '+' tray and enter Settings
    service.onOpenPanel(KeyboardFeaturePanels.PanelMode.AI_CHAT)
    val plusBtnField = KeyboardAiPanel::class.java.getDeclaredField("btnPlusLeft").apply { isAccessible = true }
    (plusBtnField.get(aiPanel) as android.view.View).performClick()
    val plusTrayField = KeyboardAiPanel::class.java.getDeclaredField("plusTrayRow").apply { isAccessible = true }
    val plusTray = plusTrayField.get(aiPanel) as android.view.View
    assertEquals(android.view.View.VISIBLE, plusTray.visibility)

    aiPanel.switchSubView(KeyboardAiPanel.SubView.SETTINGS)
    assertEquals(KeyboardAiPanel.SubView.SETTINGS, aiPanel.currentSubView)

    // Hide keyboard window and reopen -> must land strictly on CHAT with '+' tray closed
    service.onWindowHidden()
    service.onStartInputView(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)
    service.onOpenPanel(KeyboardFeaturePanels.PanelMode.AI_CHAT)
    assertEquals(KeyboardAiPanel.SubView.CHAT, aiPanel.currentSubView)
    assertEquals(android.view.View.GONE, plusTray.visibility)

    // Verify NotebookLM 3-arch icon and 4-way move icon draw cleanly
    val bmp = android.graphics.Bitmap.createBitmap(48, 48, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    val nbDrawable = GboardIcons.drawable(GboardIcons.Type.NOTEBOOK, Color.WHITE, 48)
    nbDrawable.setBounds(0, 0, 48, 48)
    nbDrawable.draw(canvas)
    val moveDrawable = GboardIcons.drawable(GboardIcons.Type.MOVE_4WAY, Color.WHITE, 48)
    moveDrawable.setBounds(0, 0, 48, 48)
    moveDrawable.draw(canvas)

    // Verify Resize Overlay & Geometry Prefs
    KeyboardPrefs.setKeyboardBottomOffsetDp(ctx, 24)
    KeyboardPrefs.setKeyboardLeftInsetDp(ctx, 12)
    KeyboardPrefs.setKeyboardRightInsetDp(ctx, 16)
    assertEquals(24, KeyboardPrefs.getKeyboardBottomOffsetDp(ctx))
    assertEquals(12, KeyboardPrefs.getKeyboardLeftInsetDp(ctx))
    assertEquals(16, KeyboardPrefs.getKeyboardRightInsetDp(ctx))

    service.onOpenPanel(KeyboardFeaturePanels.PanelMode.RESIZE)
    val resizeViewField = KeyboardService::class.java.getDeclaredField("resizeOverlayView").apply { isAccessible = true }
    val resizeView = resizeViewField.get(service) as android.view.ViewGroup
    assertEquals(android.view.View.VISIBLE, resizeView.visibility)

    KeyboardPrefs.resetKeyboardGeometry(ctx)
    assertEquals(0, KeyboardPrefs.getKeyboardBottomOffsetDp(ctx))
    assertEquals(0, KeyboardPrefs.getKeyboardLeftInsetDp(ctx))
    assertEquals(0, KeyboardPrefs.getKeyboardRightInsetDp(ctx))

    controller.destroy()
  }

  @Test
  fun `main gemini tab renders synced settings and saved conversations cleanly`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    KeyboardPrefs.setGeminiModel(ctx, "gemini-3.5-flash-lite")
    KeyboardPrefs.setAiCustomInstructions(ctx, "Luôn trả lời ngắn")
    val convo = AiChatStore.createNewConversation(ctx)
    AiChatStore.appendMessage(ctx, convo.id, AiChatMessage(role = "user", text = "Test prompt"))

    val actController = Robolectric.buildActivity(MainActivity::class.java)
    val activity = actController.create().start().resume().get()
    val geminiTabField = MainActivity::class.java.getDeclaredField("geminiTab").apply { isAccessible = true }
    val geminiTab = geminiTabField.get(activity) as MainGeminiTab
    geminiTab.refresh()
    assertEquals("gemini-3.5-flash-lite", KeyboardPrefs.getGeminiModel(activity))
    assertEquals("Luôn trả lời ngắn", KeyboardPrefs.getAiCustomInstructions(activity))
    actController.destroy()
  }

  @Test
  fun `resize drag uses GPU transform during move and commits on release while inline sound haptic syncs prefs`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    KeyboardPrefs.resetKeyboardGeometry(ctx)
    KeyboardPrefs.setKeyHeightDp(ctx, 48)
    KeyboardPrefs.setSoundEnabled(ctx, true)
    KeyboardPrefs.setSoundVolumePct(ctx, 80)
    KeyboardPrefs.setHapticEnabled(ctx, true)
    KeyboardPrefs.setHapticDurationMs(ctx, 22)

    val controller = Robolectric.buildService(KeyboardService::class.java)
    val service = controller.create().get()
    val root = service.onCreateInputView() as android.view.ViewGroup
    service.onStartInput(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)
    service.onStartInputView(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)

    root.measure(
      android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
      android.view.View.MeasureSpec.makeMeasureSpec(900, android.view.View.MeasureSpec.EXACTLY)
    )
    root.layout(0, 0, root.measuredWidth, root.measuredHeight)

    // 1. Enter RESIZE mode & verify GPU transform preview without mutating prefs until commit
    service.onOpenPanel(KeyboardFeaturePanels.PanelMode.RESIZE)
    val stackField = KeyboardService::class.java.getDeclaredField("keyboardBodyStack").apply { isAccessible = true }
    val stack = stackField.get(service) as android.widget.FrameLayout
    val overlayHelperField = KeyboardService::class.java.getDeclaredField("resizeOverlayHelper").apply { isAccessible = true }
    val helper = overlayHelperField.get(service) as KeyboardResizeOverlay
    val previewMethod = KeyboardService::class.java.getDeclaredMethod(
      "applyResizeVisualTransform",
      KeyboardResizeOverlay.Geometry::class.java,
      KeyboardResizeOverlay.Geometry::class.java
    ).apply { isAccessible = true }
    val startGeom = KeyboardResizeOverlay.Geometry(48, 0, 0, 0)
    val previewGeom = KeyboardResizeOverlay.Geometry(58, 30, 12, 12)
    previewMethod.invoke(service, startGeom, previewGeom)
    assertTrue(stack.scaleY > 1f)
    assertTrue(stack.scaleX < 1f)
    assertTrue(stack.translationY < 0f)
    assertTrue(stack.translationX > 0f)
    // Prefs remain untouched during preview drag
    assertEquals(48, KeyboardPrefs.getKeyHeightDp(ctx))
    assertEquals(0, KeyboardPrefs.getKeyboardBottomOffsetDp(ctx))

    // Reset transform on release
    val resetMethod = KeyboardService::class.java.getDeclaredMethod("resetResizeVisualTransform").apply { isAccessible = true }
    resetMethod.invoke(service)
    assertEquals(1f, stack.scaleY, 0.001f)
    assertEquals(0f, stack.translationY, 0.001f)
    helper.updateHeightBadge(startGeom)

    // 2. Open inline Sound & Haptic panel directly from feature action (no MainActivity launch)
    val fpField = KeyboardService::class.java.getDeclaredField("featurePanels").apply { isAccessible = true }
    val fp = fpField.get(service) as KeyboardFeaturePanels
    fp.triggerFeatureAction("sound_haptic")
    val shPanelField = KeyboardService::class.java.getDeclaredField("soundHapticPanel").apply { isAccessible = true }
    val shPanel = shPanelField.get(service) as android.widget.LinearLayout
    assertEquals(android.view.View.VISIBLE, shPanel.visibility)

    // 3. Verify HAPTIC_PHONE drawable & new sound volume / haptic duration prefs sync
    val phoneIcon = GboardIcons.drawable(GboardIcons.Type.HAPTIC_PHONE, Color.WHITE, 48)
    val bmp = android.graphics.Bitmap.createBitmap(48, 48, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    phoneIcon.setBounds(0, 0, 48, 48)
    phoneIcon.draw(canvas)

    KeyboardPrefs.setSoundVolumePct(ctx, 45)
    KeyboardPrefs.setHapticDurationMs(ctx, 64)
    fp.refreshSoundHapticState()
    assertEquals(45, KeyboardPrefs.getSoundVolumePct(ctx))
    assertEquals(64, KeyboardPrefs.getHapticDurationMs(ctx))
    controller.destroy()

    // 4. Verify MainKeyboardTab reflects synced sound volume and haptic duration
    val actController = Robolectric.buildActivity(MainActivity::class.java)
    val activity = actController.create().start().resume().get()
    val kbTabField = MainActivity::class.java.getDeclaredField("keyboardTab").apply { isAccessible = true }
    val kbTab = kbTabField.get(activity) as MainKeyboardTab
    kbTab.refresh()
    val volSeekField = MainKeyboardTab::class.java.getDeclaredField("soundVolumeSeekBar").apply { isAccessible = true }
    val hapSeekField = MainKeyboardTab::class.java.getDeclaredField("hapticSeekBar").apply { isAccessible = true }
    assertEquals(45, (volSeekField.get(kbTab) as android.widget.SeekBar).progress)
    assertEquals(64 - KeyboardPrefs.MIN_HAPTIC_DURATION_MS, (hapSeekField.get(kbTab) as android.widget.SeekBar).progress)
    actController.destroy()
  }

  @Test
  fun `inline translate live composing language picker inline font size and right quick pin button work together`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    KeyboardPrefs.setToolbarItems(ctx, KeyboardPrefs.DEFAULT_TOOLBAR_ITEMS)
    KeyboardPrefs.setRightQuickPinItem(ctx, "")
    KeyboardPrefs.setKeyFontSizeSp(ctx, 19)

    val controller = Robolectric.buildService(KeyboardService::class.java)
    val service = controller.create().get()
    val root = service.onCreateInputView() as android.view.ViewGroup
    service.onStartInput(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)
    service.onStartInputView(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)

    root.measure(
      android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
      android.view.View.MeasureSpec.makeMeasureSpec(950, android.view.View.MeasureSpec.EXACTLY)
    )
    root.layout(0, 0, root.measuredWidth, root.measuredHeight)

    // 1. Google Translate [G][文] icon draws cleanly & Translate panel uses inline language picker + live composing
    val trDrawable = GboardIcons.drawable(GboardIcons.Type.TRANSLATE, Color.WHITE, 48)
    val trBmp = android.graphics.Bitmap.createBitmap(48, 48, android.graphics.Bitmap.Config.ARGB_8888)
    val trCanvas = android.graphics.Canvas(trBmp)
    trDrawable.setBounds(0, 0, 48, 48)
    trDrawable.draw(trCanvas)

    val fpField = KeyboardService::class.java.getDeclaredField("featurePanels").apply { isAccessible = true }
    val fp = fpField.get(service) as KeyboardFeaturePanels
    val toolbarContainerField = KeyboardService::class.java.getDeclaredField("toolbarContainer").apply { isAccessible = true }
    val toolbarContainer = toolbarContainerField.get(service) as android.widget.LinearLayout
    val btnGridField = KeyboardService::class.java.getDeclaredField("btnGridMenu").apply { isAccessible = true }
    val btnGrid = btnGridField.get(service) as android.widget.ImageButton
    val btnRightPinField = KeyboardService::class.java.getDeclaredField("btnRightQuickPin").apply { isAccessible = true }
    val btnRightPin = btnRightPinField.get(service) as android.widget.ImageButton

    // Top-left 4-grid has pill background; top-right quick-pin has NO circular background while empty
    assertEquals(3, toolbarContainer.childCount)
    assertTrue(toolbarContainer.getChildAt(0) === btnGrid)
    assertTrue(toolbarContainer.getChildAt(2) === btnRightPin)
    assertTrue(btnGrid.background is android.graphics.drawable.StateListDrawable)
    assertNull(btnRightPin.background)

    val gridIdleBgField = KeyboardService::class.java.getDeclaredField("gridIdleBg").apply { isAccessible = true }
    val rightPinIdleBgField = KeyboardService::class.java.getDeclaredField("rightPinIdleBg").apply { isAccessible = true }
    assertNotNull(gridIdleBgField.get(service))
    assertNotNull(rightPinIdleBgField.get(service))

    // Open Translate panel & toggle language picker inside lowerDeckFrame
    fp.triggerFeatureAction("translate")
    val btnDstLangField = KeyboardFeaturePanels::class.java.getDeclaredField("btnDstLang").apply { isAccessible = true }
    val btnDstLang = btnDstLangField.get(fp) as android.widget.Button
    btnDstLang.performClick()
    assertTrue(fp.isTranslateLangPickerOpen())
    val pickerPanelField = KeyboardService::class.java.getDeclaredField("translateLangPickerPanel").apply { isAccessible = true }
    val pickerPanel = pickerPanelField.get(service) as android.widget.FrameLayout
    assertEquals(android.view.View.VISIBLE, pickerPanel.visibility)

    // Pick "Tiếng Thái" inside picker list -> saves pref & closes picker cleanly
    val pickerListField = KeyboardFeaturePanels::class.java.getDeclaredField("translateLangPickerList").apply { isAccessible = true }
    val pickerList = pickerListField.get(fp) as android.widget.LinearLayout
    val thaiRow = (0 until pickerList.childCount)
      .map { pickerList.getChildAt(it) }
      .firstOrNull { it.contentDescription == "Tiếng Thái" }
    assertNotNull(thaiRow)
    thaiRow!!.performClick()
    assertFalse(fp.isTranslateLangPickerOpen())
    assertEquals(android.view.View.GONE, pickerPanel.visibility)
    assertEquals("Tiếng Thái", KeyboardPrefs.prefs(ctx).getString(KeyboardPrefs.KEY_TRANSLATE_DST, ""))

    // 2. Open inline Font Size panel directly from feature action -> updates KEY_FONT_SIZE_SP & live key TextViews
    fp.triggerFeatureAction("font_size")
    val fontSizePanelField = KeyboardService::class.java.getDeclaredField("fontSizePanel").apply { isAccessible = true }
    val fontSizePanel = fontSizePanelField.get(service) as android.widget.LinearLayout
    assertEquals(android.view.View.VISIBLE, fontSizePanel.visibility)

    val bannerField = KeyboardFeaturePanels::class.java.getDeclaredField("fontSizePreviewBanner").apply { isAccessible = true }
    assertNotNull(bannerField.get(fp))

    val fsSeekField = KeyboardFeaturePanels::class.java.getDeclaredField("inlineFontSizeSeekBar").apply { isAccessible = true }
    val fsSeek = fsSeekField.get(fp) as android.widget.SeekBar
    assertEquals(19 - KeyboardPrefs.MIN_FONT_SIZE_SP, fsSeek.progress)
    KeyboardPrefs.setKeyFontSizeSp(ctx, 23)
    service.onFontSizeChanged(23)
    fp.refreshFontSizeState()
    assertEquals(23 - KeyboardPrefs.MIN_FONT_SIZE_SP, fsSeek.progress)

    val keyViewsField = KeyboardService::class.java.getDeclaredField("abcLetterViews").apply { isAccessible = true }
    @Suppress("UNCHECKED_CAST")
    val firstLetterTv = (keyViewsField.get(service) as List<Pair<android.widget.TextView, Char>>).first().first
    val expectedPx = android.util.TypedValue.applyDimension(
      android.util.TypedValue.COMPLEX_UNIT_SP,
      23f,
      ctx.resources.displayMetrics
    )
    assertEquals(expectedPx, firstLetterTv.textSize, 0.5f)

    // 3. Drag a Hub feature onto btnRightQuickPin -> pins single feature and removes from Hub
    service.onOpenPanel(KeyboardFeaturePanels.PanelMode.HUB_GRID)
    root.measure(
      android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
      android.view.View.MeasureSpec.makeMeasureSpec(950, android.view.View.MeasureSpec.EXACTLY)
    )
    root.layout(0, 0, root.measuredWidth, root.measuredHeight)

    val dcField = KeyboardService::class.java.getDeclaredField("dragController").apply { isAccessible = true }
    val dc = dcField.get(service) as KeyboardDragController
    val visibleBefore = fp.getHubVisibleTiles()
    val resizeTile = visibleBefore["resize"]!!

    fun rootCenterOf(v: android.view.View): Pair<Float, Float> {
      var x = v.width / 2f
      var y = v.height / 2f
      var cur: android.view.View? = v
      while (cur != null && cur !== root) {
        x += cur.left - cur.scrollX
        y += cur.top - cur.scrollY
        cur = cur.parent as? android.view.View
      }
      return x to y
    }

    val (sx, sy) = rootCenterOf(resizeTile)
    val (rx, ry) = rootCenterOf(btnRightPin)
    dc.startDrag("resize", KeyboardDragController.FROM_HUB_INDEX, sx, sy, resizeTile)
    dc.updateDrag(rx, ry)
    dc.endDrag(rx, ry)

    assertEquals("resize", KeyboardPrefs.getRightQuickPinItem(ctx))
    assertNotNull(btnRightPin.drawable)
    assertTrue(btnRightPin.background is android.graphics.drawable.StateListDrawable)
    assertFalse("resize" in fp.getHubVisibleTiles())

    // Drag from btnRightQuickPin down to deck -> unpins back to Hub & removes circular background
    val lowerDeckField = KeyboardService::class.java.getDeclaredField("lowerDeckFrame").apply { isAccessible = true }
    val lowerDeck = lowerDeckField.get(service) as android.view.View
    val (dx, dy) = rootCenterOf(lowerDeck)
    dc.startDrag("resize", KeyboardDragController.FROM_RIGHT_PIN_INDEX, rx, ry, btnRightPin)
    dc.updateDrag(dx, dy)
    dc.endDrag(dx, dy)

    assertEquals("", KeyboardPrefs.getRightQuickPinItem(ctx))
    assertNull(btnRightPin.drawable)
    assertNull(btnRightPin.background)
    assertTrue("resize" in fp.getHubVisibleTiles())

    controller.destroy()
  }

  @Test
  fun `concurrent ai notebook clipboard key hints modes clean headers and popular settings work cleanly`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    KeyboardPrefs.setShowKeyHints(ctx, true)
    KeyboardPrefs.setKeyboardMode(ctx, KeyboardPrefs.MODE_STANDARD)
    KeyboardPrefs.setKeyboardPinned(ctx, false)

    // 1. Icons draw cleanly including new NUMBER_ROW, AI_SPARK, and keyboard mode icons
    val bmp = android.graphics.Bitmap.createBitmap(48, 48, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    listOf(
      GboardIcons.Type.NUMBER_ROW,
      GboardIcons.Type.AI_SPARK,
      GboardIcons.Type.MODE_FLOATING,
      GboardIcons.Type.MODE_SPLIT,
      GboardIcons.Type.MODE_ONE_HANDED
    ).forEach { iconType ->
      val d = GboardIcons.drawable(iconType, Color.WHITE, 48)
      d.setBounds(0, 0, 48, 48)
      d.draw(canvas)
    }

    // 2. Fast translation prompt & LivePreviewBanner.updateFontSizeOnly
    val compactPrompt = GeminiClient.buildCompactTranslatePrompt("Tiếng Việt", "Tiếng Anh", "xin chào")
    assertTrue(compactPrompt.contains("xin chào"))
    assertTrue(compactPrompt.contains("Tiếng Anh"))
    val banner = ThemePreviewWidget.LivePreviewBanner(ctx)
    banner.bindCurrent()
    banner.updateFontSizeOnly(22)

    // 3. Boot KeyboardService & verify key hints, simultaneous panels, clean headers, and keyboard modes
    val controller = Robolectric.buildService(KeyboardService::class.java)
    val service = controller.create().get()
    service.onCreateInputView()
    service.onStartInput(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)
    service.onStartInputView(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)

    val fpField = KeyboardService::class.java.getDeclaredField("featurePanels").apply { isAccessible = true }
    val fp = fpField.get(service) as KeyboardFeaturePanels

    // Sound & Haptic, Font Size, Mode, Emoji, Clipboard, TextEdit titles moved onto blurred toolbar while hiding quick-access icons
    val titleTv = KeyboardService::class.java.getDeclaredField("toolbarPanelTitleView").apply { isAccessible = true }
      .get(service) as android.widget.TextView
    val slotsRow = KeyboardService::class.java.getDeclaredField("toolbarSlotsRow").apply { isAccessible = true }
      .get(service) as android.view.View
    val rightPin = KeyboardService::class.java.getDeclaredField("btnRightQuickPin").apply { isAccessible = true }
      .get(service) as android.view.View

    listOf(
      KeyboardFeaturePanels.PanelMode.SOUND_HAPTIC to "Âm thanh & Rung",
      KeyboardFeaturePanels.PanelMode.FONT_SIZE to "Cỡ chữ",
      KeyboardFeaturePanels.PanelMode.MODE to "Chế độ bàn phím",
      KeyboardFeaturePanels.PanelMode.EMOJI to "Emoji",
      KeyboardFeaturePanels.PanelMode.CLIPBOARD to "Bộ nhớ tạm",
      KeyboardFeaturePanels.PanelMode.TEXT_EDIT to "Chỉnh sửa văn bản"
    ).forEach { (panelMode, expectedTitle) ->
      service.onOpenPanel(panelMode)
      assertEquals(android.view.View.VISIBLE, titleTv.visibility)
      assertEquals(expectedTitle, titleTv.text.toString())
      assertEquals(android.view.View.GONE, slotsRow.visibility)
      assertEquals(android.view.View.GONE, rightPin.visibility)
    }
    service.onOpenPanel(KeyboardFeaturePanels.PanelMode.HUB_GRID)
    assertEquals(android.view.View.GONE, titleTv.visibility)
    assertEquals(android.view.View.VISIBLE, slotsRow.visibility)
    assertEquals(android.view.View.VISIBLE, rightPin.visibility)
    service.onOpenPanel(KeyboardFeaturePanels.PanelMode.NONE)

    // Simultaneous AI_CHAT + CLIPBOARD (and NOTEBOOK + CLIPBOARD)
    val aiPanelView = KeyboardService::class.java.getDeclaredField("aiPanel").apply { isAccessible = true }
      .get(service) as android.view.View
    val nbPanelView = KeyboardService::class.java.getDeclaredField("notebookPanel").apply { isAccessible = true }
      .get(service) as android.view.View
    val clipPanelView = KeyboardService::class.java.getDeclaredField("clipboardPanel").apply { isAccessible = true }
      .get(service) as android.view.View

    service.onOpenPanel(KeyboardFeaturePanels.PanelMode.AI_CHAT)
    service.onOpenPanel(KeyboardFeaturePanels.PanelMode.CLIPBOARD)
    assertEquals(android.view.View.VISIBLE, aiPanelView.visibility)
    assertEquals(android.view.View.VISIBLE, clipPanelView.visibility)

    service.onCommitToHost("snippet_ai")
    assertEquals("snippet_ai", fp.bufferForTarget(KeyboardFeaturePanels.InputTarget.INLINE_AI)!!.fullText())

    // Pressing grid menu closes lower panel while preserving top AI panel
    val btnGrid = KeyboardService::class.java.getDeclaredField("btnGridMenu").apply { isAccessible = true }
      .get(service) as android.view.View
    btnGrid.performClick()
    assertEquals(android.view.View.VISIBLE, aiPanelView.visibility)
    assertEquals(android.view.View.GONE, clipPanelView.visibility)

    // Switch top panel to NOTEBOOK and open CLIPBOARD alongside it
    service.onOpenPanel(KeyboardFeaturePanels.PanelMode.NOTEBOOK)
    service.onOpenPanel(KeyboardFeaturePanels.PanelMode.CLIPBOARD)
    assertEquals(android.view.View.VISIBLE, nbPanelView.visibility)
    assertEquals(android.view.View.VISIBLE, clipPanelView.visibility)
    service.onCommitToHost("snippet_nb")
    assertEquals("snippet_nb", fp.bufferForTarget(KeyboardFeaturePanels.InputTarget.INLINE_NOTEBOOK)!!.fullText())

    // Keyboard modes: Mode panel opens, FLOATING shows handle bar, ONE_HANDED shows gutter, SPLIT switches mode
    service.onOpenPanel(KeyboardFeaturePanels.PanelMode.NONE)
    fp.triggerFeatureAction("mode")
    val modePanelView = KeyboardService::class.java.getDeclaredField("modePanel").apply { isAccessible = true }
      .get(service) as android.view.View
    assertEquals(android.view.View.VISIBLE, modePanelView.visibility)

    val floatingBar = KeyboardService::class.java.getDeclaredField("floatingHandleBar").apply { isAccessible = true }
      .get(service) as android.view.View
    val leftGutter = KeyboardService::class.java.getDeclaredField("oneHandedLeftGutter").apply { isAccessible = true }
      .get(service) as android.view.View
    val rightGutter = KeyboardService::class.java.getDeclaredField("oneHandedRightGutter").apply { isAccessible = true }
      .get(service) as android.view.View

    service.onKeyboardModeChanged(KeyboardPrefs.MODE_FLOATING)
    assertEquals(KeyboardPrefs.MODE_FLOATING, KeyboardPrefs.getKeyboardMode(ctx))
    assertEquals(android.view.View.VISIBLE, floatingBar.visibility)

    service.onKeyboardModeChanged(KeyboardPrefs.MODE_ONE_HANDED)
    assertEquals(android.view.View.GONE, floatingBar.visibility)
    assertTrue(leftGutter.visibility == android.view.View.VISIBLE || rightGutter.visibility == android.view.View.VISIBLE)

    service.onKeyboardModeChanged(KeyboardPrefs.MODE_SPLIT)
    assertEquals(KeyboardPrefs.MODE_SPLIT, KeyboardPrefs.getKeyboardMode(ctx))
    service.onKeyboardModeChanged(KeyboardPrefs.MODE_STANDARD)
    assertEquals(KeyboardPrefs.MODE_STANDARD, KeyboardPrefs.getKeyboardMode(ctx))

    // Key secondary hints toggle
    val pageAbc = KeyboardService::class.java.getDeclaredField("pageAbcView").apply { isAccessible = true }
      .get(service) as android.view.ViewGroup
    assertTrue(pageAbc.childCount >= 3)
    KeyboardPrefs.setShowKeyHints(ctx, false)
    assertFalse(KeyboardPrefs.isShowKeyHints(ctx))
    KeyboardPrefs.setShowKeyHints(ctx, true)
    assertTrue(KeyboardPrefs.isShowKeyHints(ctx))

    controller.destroy()

    // 4. MainKeyboardTab "Cài đặt phổ biến" cards toggle prefs & stay synced with switches
    val actController = Robolectric.buildActivity(MainActivity::class.java)
    val activity = actController.create().start().resume().get()
    val kbTab = MainActivity::class.java.getDeclaredField("keyboardTab").apply { isAccessible = true }
      .get(activity) as MainKeyboardTab
    val numCard = MainKeyboardTab::class.java.getDeclaredField("popularNumberCard").apply { isAccessible = true }
      .get(kbTab) as android.view.View
    val hintsCard = MainKeyboardTab::class.java.getDeclaredField("popularHintsCard").apply { isAccessible = true }
      .get(kbTab) as android.view.View
    val popupCard = MainKeyboardTab::class.java.getDeclaredField("popularPopupCard").apply { isAccessible = true }
      .get(kbTab) as android.view.View
    val hintsSwitch = MainKeyboardTab::class.java.getDeclaredField("keyHintsSwitch").apply { isAccessible = true }
      .get(kbTab) as LightToggleView

    val initialNum = KeyboardPrefs.isShowNumberRow(activity)
    numCard.performClick()
    assertEquals(!initialNum, KeyboardPrefs.isShowNumberRow(activity))

    val initialHints = KeyboardPrefs.isShowKeyHints(activity)
    hintsCard.performClick()
    assertEquals(!initialHints, KeyboardPrefs.isShowKeyHints(activity))
    assertEquals(!initialHints, hintsSwitch.isChecked)

    val initialPopup = KeyboardPrefs.isKeyPopupEnabled(activity)
    popupCard.performClick()
    assertEquals(!initialPopup, KeyboardPrefs.isKeyPopupEnabled(activity))

    actController.destroy()

    // 5. Quick Settings tile label & overlay service
    assertEquals("LightKeyboard", ctx.getString(R.string.qs_tile_keyboard))
    val tileService = Robolectric.buildService(KeyboardQuickTileService::class.java).create().get()
    assertNotNull(tileService)
    PinnedKeyboardOverlayService.setImeActive(ctx, true)
    PinnedKeyboardOverlayService.setImeActive(ctx, false)
  }

  @Test
  fun `inline cursor editing scrolling mode panel layout and unified pinned overlay engine work cleanly`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()

    // 1. InlineTextBuffer cursor positioning, mid-text insertion, multiline vertical navigation, and tap offset mapping
    val buf = InlineTextBuffer()
    buf.setText("line1\nline2345\nline3")
    assertEquals(buf.fullText().length, buf.caretIndex())
    buf.setCursorPosition(3)
    assertEquals(3, buf.caretIndex())
    buf.appendLetter('X', useVietnamese = false)
    assertEquals("linXe1\nline2345\nline3", buf.fullText())
    buf.backspace(useVietnamese = false)
    assertEquals("line1\nline2345\nline3", buf.fullText())

    buf.moveCursorEnd()
    assertEquals(5, buf.caretIndex())
    buf.moveCursorVertical(1)
    assertEquals(11, buf.caretIndex()) // after "line1\nline2"
    buf.moveCursorHome()
    assertEquals(6, buf.caretIndex())
    assertEquals(0, buf.logicalIndexFromDisplayOffset(0, isFocused = true))
    assertEquals(7, buf.logicalIndexFromDisplayOffset(8, isFocused = true))

    // 2. MaxHeightScrollView enforces maxHeightPx on long multi-line text (lines 1-7)
    val maxH = 120
    val scrollBox = MaxHeightScrollView(ctx, maxH)
    val tv = android.widget.TextView(ctx).apply {
      text = (1..10).joinToString("\n") { "line $it content" }
    }
    scrollBox.addView(tv)
    scrollBox.measure(
      android.view.View.MeasureSpec.makeMeasureSpec(500, android.view.View.MeasureSpec.EXACTLY),
      android.view.View.MeasureSpec.makeMeasureSpec(1000, android.view.View.MeasureSpec.AT_MOST)
    )
    assertTrue(scrollBox.measuredHeight <= maxH)

    // 3. Inline DPAD cursor movement routes into AI / Translate / NotebookLM buffers & Mode panel uses 2 non-clipped rows
    val imeCtrl = Robolectric.buildService(KeyboardService::class.java)
    val ime = imeCtrl.create().get()
    ime.onCreateInputView()
    ime.onStartInput(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)
    ime.onStartInputView(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)

    val fpField = KeyboardService::class.java.getDeclaredField("featurePanels").apply { isAccessible = true }
    val fp = fpField.get(ime) as KeyboardFeaturePanels
    ime.onOpenPanel(KeyboardFeaturePanels.PanelMode.AI_CHAT)
    val aiBuf = fp.bufferForTarget(KeyboardFeaturePanels.InputTarget.INLINE_AI)!!
    aiBuf.setText("abcd")
    ime.onSendKeyEvent(android.view.KeyEvent.KEYCODE_DPAD_LEFT)
    ime.onSendKeyEvent(android.view.KeyEvent.KEYCODE_DPAD_LEFT)
    ime.onCommitToHost("Z")
    assertEquals("abZcd", aiBuf.fullText())

    val modePanel = KeyboardService::class.java.getDeclaredField("modePanel").apply { isAccessible = true }
      .get(ime) as android.widget.LinearLayout
    assertEquals(2, modePanel.childCount) // 2 balanced rows, no internal header or GridLayout clipping

    imeCtrl.destroy()

    // 4. Unified PinnedKeyboardOverlayService builds full LightKeyboardEngine
    KeyboardPrefs.setKeyboardPinned(ctx, true)
    val overlayCtrl = Robolectric.buildService(PinnedKeyboardOverlayService::class.java)
    val overlaySvc = overlayCtrl.create().get()
    val ensureEngineMethod = PinnedKeyboardOverlayService::class.java.getDeclaredMethod("ensureEngine").apply {
      isAccessible = true
    }
    val overlayEngine = ensureEngineMethod.invoke(overlaySvc) as LightKeyboardEngine
    val overlayRootView = overlayEngine.buildInputView()
    assertNotNull(overlayRootView)
    assertTrue(overlayEngine.featurePanels.getHubVisibleTiles().size >= 5)
    assertEquals(android.view.View.VISIBLE, overlayEngine.toolbarSlotsRow.visibility)
    overlayCtrl.destroy()
    KeyboardPrefs.setKeyboardPinned(ctx, false)
  }

  @Test
  fun `touch to copy extractor service result sheet and hub integration work silently without tts`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()

    // 1. Registered in Prefs, Hub migration, FeaturePanels, and Icon draws cleanly
    assertTrue("touch_copy" in KeyboardPrefs.VALID_FEATURE_IDS)
    assertTrue("touch_copy" in KeyboardPrefs.DEFAULT_HUB_ORDER)
    KeyboardPrefs.prefs(ctx).edit().putString(KeyboardPrefs.KEY_HUB_ORDER, "theme,clipboard,settings").apply()
    assertTrue("touch_copy" in KeyboardPrefs.getHubOrder(ctx))
    assertEquals("Chạm để chép", KeyboardFeaturePanels.descriptorFor("touch_copy")?.hubLabel)

    val touchBmp = android.graphics.Bitmap.createBitmap(48, 48, android.graphics.Bitmap.Config.ARGB_8888)
    val touchCanvas = android.graphics.Canvas(touchBmp)
    val touchIcon = GboardIcons.drawable(GboardIcons.Type.TOUCH_COPY, Color.WHITE, 48)
    touchIcon.setBounds(0, 0, 48, 48)
    touchIcon.draw(touchCanvas)

    // 2. TouchCopyNodeExtractor handles leaf, container subtree deduplication, blank oversized rejection, and own HUD exclusion
    val leafNode = android.view.accessibility.AccessibilityNodeInfo().apply {
      text = "Mã xác thực 482910"
      isVisibleToUser = true
      setBoundsInScreen(android.graphics.Rect(100, 200, 500, 280))
    }
    val leafCap = TouchCopyNodeExtractor.extractFromHoveredNode(leafNode, 1080, 2400)
    assertNotNull(leafCap)
    assertEquals("Mã xác thực 482910", leafCap!!.text)
    assertEquals(android.graphics.Rect(100, 200, 500, 280), leafCap.bounds)

    val cardParent = android.view.accessibility.AccessibilityNodeInfo().apply {
      isVisibleToUser = true
      setBoundsInScreen(android.graphics.Rect(40, 300, 1040, 600))
    }
    val child1 = android.view.accessibility.AccessibilityNodeInfo().apply {
      text = "Ngân hàng ABC"
      isVisibleToUser = true
      setBoundsInScreen(android.graphics.Rect(60, 320, 400, 380))
    }
    val child2 = android.view.accessibility.AccessibilityNodeInfo().apply {
      contentDescription = "Số dư: 12.500.000đ"
      isVisibleToUser = true
      setBoundsInScreen(android.graphics.Rect(60, 400, 600, 460))
    }
    val shadowCard = org.robolectric.Shadows.shadowOf(cardParent)
    shadowCard.addChild(child1)
    shadowCard.addChild(child2)
    val cardCap = TouchCopyNodeExtractor.extractFromHoveredNode(cardParent, 1080, 2400)
    assertNotNull(cardCap)
    assertEquals("Ngân hàng ABC\nSố dư: 12.500.000đ", cardCap!!.text)

    val giantBlankRoot = android.view.accessibility.AccessibilityNodeInfo().apply {
      isVisibleToUser = true
      setBoundsInScreen(android.graphics.Rect(0, 0, 1080, 2300))
    }
    org.robolectric.Shadows.shadowOf(giantBlankRoot).addChild(child1)
    assertNull(TouchCopyNodeExtractor.extractFromHoveredNode(giantBlankRoot, 1080, 2400))

    val hudNode = android.view.accessibility.AccessibilityNodeInfo().apply {
      packageName = ctx.packageName
      contentDescription = TouchCopyNodeExtractor.OVERLAY_HUD_MARKER
      isVisibleToUser = true
    }
    assertTrue(TouchCopyNodeExtractor.isOwnTouchCopyOverlay(hudNode, ctx.packageName))

    // 3. TouchCopyAccessibilityService toggles FLAG_REQUEST_TOUCH_EXPLORATION_MODE ONLY while pick mode is active
    val svcController = Robolectric.buildService(TouchCopyAccessibilityService::class.java)
    val svc = svcController.create().get()
    val onConnect = TouchCopyAccessibilityService::class.java.getDeclaredMethod("onServiceConnected").apply {
      isAccessible = true
    }
    onConnect.invoke(svc)
    assertFalse(TouchCopyAccessibilityService.isPickModeActive)
    assertEquals(
      0,
      svc.currentServiceFlags and android.accessibilityservice.AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE
    )

    assertTrue(TouchCopyAccessibilityService.startPickMode(ctx))
    assertTrue(TouchCopyAccessibilityService.isPickModeActive)
    assertTrue(
      (svc.currentServiceFlags and android.accessibilityservice.AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE) != 0
    )

    // 4. Completing pick renders TouchCopySweepSheet inside Accessibility overlay with ZERO background Activity popup
    val completeMethod = TouchCopyAccessibilityService::class.java.getDeclaredMethod(
      "completePickWithText",
      String::class.java
    ).apply { isAccessible = true }
    completeMethod.invoke(svc, "Mã OTP là 849201 hết hạn sau 60s")

    assertFalse(TouchCopyAccessibilityService.isPickModeActive)
    assertEquals(
      0,
      svc.currentServiceFlags and android.accessibilityservice.AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE
    )
    val refs = svc.activeResultRefs
    assertNotNull(refs)
    assertNotNull(svc.activeResultOverlay)
    // Verify no TouchCopyResultActivity was started from the service
    assertNull(org.robolectric.Shadows.shadowOf(svc).peekNextStartedActivity())

    // Custom SweepSelectTextView supports continuous finger sweep selection & single tap without system selection popups
    val sweepTv = refs!!.textView
    val raw = sweepTv.text.toString()
    val otpIdx = raw.indexOf("849201")
    sweepTv.setSelectionRange(otpIdx, otpIdx + 6)
    assertEquals("849201", sweepTv.getSelectedText())

    refs.btnCopySelection.performClick()
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    assertEquals("849201", cm.primaryClip?.getItemAt(0)?.text?.toString())
    val store = ClipboardStore(ctx).apply { load() }
    assertTrue(store.items.any { it.text == "849201" })
    assertNull(svc.activeResultOverlay)

    // Copy All & Select All also work inside overlay without launching any Activity
    svc.showResultOverlay("Dòng một\nDòng hai")
    val refs2 = svc.activeResultRefs!!
    refs2.btnSelectAll.performClick()
    assertEquals("Dòng một\nDòng hai", refs2.textView.getSelectedText())
    refs2.btnCopyAll.performClick()
    assertEquals("Dòng một\nDòng hai", cm.primaryClip?.getItemAt(0)?.text?.toString())
    assertNull(svc.activeResultOverlay)
    assertNull(org.robolectric.Shadows.shadowOf(svc).peekNextStartedActivity())

    svcController.destroy()

    // 5. MainKeyboardTab exposes Touch-to-Copy status & floating toggle pref sync, and permission guide skips popup dialogs
    val actCtrl = Robolectric.buildActivity(MainActivity::class.java)
    val mainAct = actCtrl.create().start().resume().get()
    val kbTab = MainActivity::class.java.getDeclaredField("keyboardTab").apply { isAccessible = true }
      .get(mainAct) as MainKeyboardTab
    val floatingSwitch = MainKeyboardTab::class.java.getDeclaredField("touchCopyFloatingSwitch").apply { isAccessible = true }
      .get(kbTab) as LightToggleView
    assertFalse(KeyboardPrefs.isTouchCopyFloatingButtonEnabled(mainAct))
    floatingSwitch.performClick()
    assertTrue(KeyboardPrefs.isTouchCopyFloatingButtonEnabled(mainAct))
    KeyboardPrefs.setTouchCopyFloatingButtonEnabled(mainAct, false)

    TouchCopyAccessibilityService.openPermissionGuide(mainAct)
    val startedSettingsIntent = org.robolectric.Shadows.shadowOf(mainAct).peekNextStartedActivity()
    assertEquals(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS, startedSettingsIntent?.action)
    actCtrl.destroy()
  }

  @Test
  fun `pinned ime stays in real KeyboardService without flicker and pauses during touch copy`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    KeyboardPrefs.setKeyboardPinned(ctx, false)

    val imeCtrl = Robolectric.buildService(KeyboardService::class.java)
    val ime = imeCtrl.create().get()
    assertTrue(KeyboardService.activeInstance === ime)
    ime.onCreateInputView()
    ime.onStartInput(EditorInfo().apply {
      packageName = "com.facebook.orca"
      inputType = InputType.TYPE_NULL
    }, false)
    ime.onStartInputView(EditorInfo().apply {
      packageName = "com.facebook.orca"
      inputType = InputType.TYPE_NULL
    }, false)
    assertTrue(ime.isImeViewCurrentlyShown)

    // 1. Toggling Pin inside KeyboardService keeps KeyboardService active with ZERO permission Activity popup or overlay start
    ime.onTogglePinKeyboard()
    assertTrue(KeyboardPrefs.isKeyboardPinned(ctx))
    assertTrue(ime.isKeyboardPinned())
    assertTrue(ime.isImeViewCurrentlyShown)
    assertFalse(PinnedKeyboardOverlayService.isShowing)
    assertNull(org.robolectric.Shadows.shadowOf(ime).peekNextStartedActivity())
    assertNull(org.robolectric.Shadows.shadowOf(ime).peekNextStartedService())

    // 2. When host hides IME (e.g., exiting chat), KeyboardService stays off overlay initially and schedules real IME re-show
    ime.onWindowHidden()
    assertFalse(ime.isImeViewCurrentlyShown)
    assertFalse(PinnedKeyboardOverlayService.isShowing)
    assertFalse(PinnedKeyboardOverlayService.isImeCurrentlyVisible)

    // 3. Touch-to-Copy pauses pinned IME re-show while active, then resumes on dismissal
    KeyboardService.pauseForScreenTool()
    val isPausedMethod = KeyboardService::class.java.getDeclaredMethod("isPausedForExternalTool").apply {
      isAccessible = true
    }
    assertTrue(isPausedMethod.invoke(ime) as Boolean)

    KeyboardService.resumeAfterScreenTool(ctx)
    assertFalse(isPausedMethod.invoke(ime) as Boolean)

    // 4. QuickShowImeActivity stays open cleanly (never self-closes on resume)
    val quickCtrl = Robolectric.buildActivity(QuickShowImeActivity::class.java)
    val quickAct = quickCtrl.create().start().resume().get()
    assertFalse(quickAct.isFinishing)
    assertTrue(QuickShowImeActivity.isHostActive())
    quickCtrl.destroy()

    // 5. Unpin clears pinned state & cancels pending re-show
    ime.onTogglePinKeyboard()
    assertFalse(KeyboardPrefs.isKeyboardPinned(ctx))
    assertEquals(0L, KeyboardService.pendingShowFromTileUntilMs)
    imeCtrl.destroy()
    assertNull(KeyboardService.activeInstance)
  }

  @Test
  fun `quick settings tile always pins keyboard with pin star icon and unpins on second tap`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    KeyboardPrefs.setKeyboardPinned(ctx, false)
    assertNotNull(ctx.getDrawable(R.drawable.ic_qs_keyboard))
    assertEquals("LightKeyboard", ctx.getString(R.string.qs_tile_keyboard))

    val tileCtrl = Robolectric.buildService(KeyboardQuickTileService::class.java)
    val tileSvc = tileCtrl.create().get()

    tileSvc.onClick()
    assertTrue(KeyboardPrefs.isKeyboardPinned(ctx))
    val launchedIntent = org.robolectric.Shadows.shadowOf(ctx as android.app.Application).nextStartedActivity
    if (launchedIntent != null) {
      assertTrue(launchedIntent.getBooleanExtra(QuickShowImeActivity.EXTRA_PIN_MODE_LAUNCH, false))
    }

    tileSvc.onClick()
    assertFalse(KeyboardPrefs.isKeyboardPinned(ctx))
  }

  @Test
  fun `pinned keyboard restores immediately after touch copy scan completes without startService`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    PinnedKeyboardOverlayHost.hide(ctx)
    KeyboardPrefs.setKeyboardPinned(ctx, true)

    val a11yCtrl = Robolectric.buildService(TouchCopyAccessibilityService::class.java)
    val a11y = a11yCtrl.create().get()
    a11y.javaClass.superclass!!.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(a11y)
    assertTrue(TouchCopyAccessibilityService.instance === a11y)

    // 1. Direct WindowManager host attaches cleanly via live AccessibilityService without startService()
    assertTrue(PinnedKeyboardOverlayHost.show(ctx))
    assertTrue(PinnedKeyboardOverlayHost.isActiveWindowAttached())
    assertTrue(PinnedKeyboardOverlayHost.isShowing)
    assertNull(org.robolectric.Shadows.shadowOf(a11y).peekNextStartedService())

    // 2. Touch-to-Copy hides overlay while picking/showing result sheet, then restores on Copy All
    KeyboardService.pauseForScreenTool()
    PinnedKeyboardOverlayService.setTemporarilyHiddenForPick(ctx, true)
    assertFalse(PinnedKeyboardOverlayHost.isShowing)
    assertTrue(PinnedKeyboardOverlayHost.isTemporarilyHidden)

    a11y.showResultOverlay("Mã xác thực 902114")
    val refs = a11y.activeResultRefs!!
    refs.btnCopyAll.performClick()
    assertNull(a11y.activeResultOverlay)
    assertTrue(PinnedKeyboardOverlayHost.isShowing)
    assertFalse(PinnedKeyboardOverlayHost.isTemporarilyHidden)

    // 3. When real KeyboardService hides for Touch-to-Copy (no pre-attached overlay), resumeAfterScreenTool
    // restores via direct WindowManager fallback if IME does not reopen on a non-input screen.
    PinnedKeyboardOverlayHost.hide(ctx)
    val imeCtrl = Robolectric.buildService(KeyboardService::class.java)
    val ime = imeCtrl.create().get()
    ime.onCreateInputView()
    KeyboardService.pauseForScreenTool()
    ime.onWindowHidden()
    assertFalse(PinnedKeyboardOverlayHost.isShowing)

    KeyboardService.resumeAfterScreenTool(ctx)
    ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
    assertTrue(PinnedKeyboardOverlayHost.isShowing)
    assertNull(org.robolectric.Shadows.shadowOf(ime).peekNextStartedService())

    PinnedKeyboardOverlayHost.hide(ctx)
    KeyboardPrefs.setKeyboardPinned(ctx, false)
    imeCtrl.destroy()
    a11yCtrl.destroy()
  }

  @Test
  fun `browser store remembers search history visited pages session state and filters ads`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    BrowserStore.clearAllBrowserMemory(ctx)
    BrowserStore.setRememberSessionEnabled(ctx, true)

    assertEquals("https://roblox.com", BrowserStore.normalizeInputToUrl("roblox.com"))
    assertTrue(BrowserStore.normalizeInputToUrl("code dragon soul").startsWith("https://www.google.com/search?q=code+dragon+soul"))
    assertTrue(BrowserStore.isAdOrTrackerHost("googleads.g.doubleclick.net"))
    assertFalse(BrowserStore.isAdOrTrackerHost("www.google.com"))
    assertTrue(BrowserStore.isGoogleTranslateUrl(BrowserStore.toGoogleTranslateUrl("https://example.com/news")))

    BrowserStore.recordSearch(ctx, "roblox wiki")
    BrowserStore.recordSearch(ctx, "google.com")
    assertEquals(listOf("google.com", "roblox wiki"), BrowserStore.getSearchHistory(ctx))
    BrowserStore.removeSearchQuery(ctx, "roblox wiki")
    assertEquals(listOf("google.com"), BrowserStore.getSearchHistory(ctx))

    BrowserStore.recordVisitedPage(ctx, "https://example.com/article", "Example Article")
    val visited = BrowserStore.getVisitedPages(ctx)
    assertEquals(1, visited.size)
    assertEquals("Example Article", visited[0].title)

    BrowserStore.saveSessionState(ctx, "https://example.com/article", "Example Article", 420, isWebViewActive = true)
    val session = BrowserStore.getSessionState(ctx)
    assertTrue(session.rememberEnabled)
    assertTrue(session.lastWasWebView)
    assertEquals("https://example.com/article", session.lastUrl)
    assertEquals(420, session.lastScrollY)

    // When memory toggle is off, new history & session snapshots are not saved
    BrowserStore.setRememberSessionEnabled(ctx, false)
    BrowserStore.clearSessionState(ctx)
    BrowserStore.recordSearch(ctx, "private query")
    BrowserStore.saveSessionState(ctx, "https://private.test", "Private", 100, isWebViewActive = true)
    assertFalse(BrowserStore.getSearchHistory(ctx).contains("private query"))
    assertFalse(BrowserStore.getSessionState(ctx).lastWasWebView)

    BrowserStore.setRememberSessionEnabled(ctx, true)
    BrowserStore.clearAllBrowserMemory(ctx)
    assertTrue(BrowserStore.getSearchHistory(ctx).isEmpty())
    assertTrue(BrowserStore.getVisitedPages(ctx).isEmpty())
  }

  @Test
  fun `keyboard browser panel opens inline search remembers navigation toggles translate and cleans up`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    BrowserStore.clearAllBrowserMemory(ctx)
    BrowserStore.setRememberSessionEnabled(ctx, true)
    KeyboardPrefs.setBrowserHeightDp(ctx, 250)

    assertTrue(KeyboardPrefs.VALID_FEATURE_IDS.contains("browser"))
    assertTrue(KeyboardPrefs.DEFAULT_HUB_ORDER.contains("browser"))
    assertNotNull(KeyboardFeaturePanels.descriptorFor("browser"))

    val imeCtrl = Robolectric.buildService(KeyboardService::class.java)
    val ime = imeCtrl.create().get()
    ime.onCreateInputView()
    val engine = ime.engine

    // 1. Open browser panel -> defaults to SEARCH_HOME with INLINE_BROWSER typing focus
    engine.onOpenPanel(KeyboardFeaturePanels.PanelMode.BROWSER)
    assertEquals(KeyboardFeaturePanels.PanelMode.BROWSER, engine.activePanel)
    assertEquals(android.view.View.VISIBLE, engine.browserPanel.visibility)
    assertEquals(KeyboardBrowserPanel.SubView.SEARCH_HOME, engine.featurePanels.browserPanel.currentSubView)

    // 2. Type query into inline search buffer and press Enter -> transitions to WEB_VIEW and saves session
    engine.featurePanels.browserPanel.searchBuffer.setText("wikipedia.org")
    engine.featurePanels.handleInlineEnter(KeyboardFeaturePanels.InputTarget.INLINE_BROWSER)

    assertEquals(KeyboardBrowserPanel.SubView.WEB_VIEW, engine.featurePanels.browserPanel.currentSubView)
    assertEquals(listOf("wikipedia.org"), BrowserStore.getSearchHistory(ctx))
    val savedSession = BrowserStore.getSessionState(ctx)
    assertTrue(savedSession.lastWasWebView)
    assertEquals("https://wikipedia.org", savedSession.lastUrl)

    // 3. Close and reopen browser panel -> remembers last open page in WEB_VIEW
    engine.onCloseTopPanel()
    assertEquals(android.view.View.GONE, engine.browserPanel.visibility)
    engine.onOpenPanel(KeyboardFeaturePanels.PanelMode.BROWSER)
    assertEquals(KeyboardBrowserPanel.SubView.WEB_VIEW, engine.featurePanels.browserPanel.currentSubView)

    // 4. Verify borderless space-saving layout, top-row search without title, and Gemini/NotebookLM height parity
    val textsInSearch = mutableListOf<String>()
    val searchHomeField = KeyboardBrowserPanel::class.java.getDeclaredField("searchHomeContainer").apply { isAccessible = true }
    val searchHomeView = searchHomeField.get(engine.featurePanels.browserPanel) as android.view.View
    collectAllTexts(searchHomeView, textsInSearch)
    assertFalse("Nhớ: Bật" in textsInSearch)
    assertFalse("Tìm" in textsInSearch)
    assertFalse("Trình duyệt" in textsInSearch)
    assertNull(findViewByContentDesc(engine.browserPanel, "Xoá bộ nhớ trình duyệt"))

    val btnSearchBackField2 = KeyboardBrowserPanel::class.java.getDeclaredField("btnSearchBack").apply { isAccessible = true }
    val searchBarBoxField = KeyboardBrowserPanel::class.java.getDeclaredField("searchBarBox").apply { isAccessible = true }
    val btnSearchBackView = btnSearchBackField2.get(engine.featurePanels.browserPanel) as android.view.View
    val searchBarBoxView = searchBarBoxField.get(engine.featurePanels.browserPanel) as android.view.View
    assertTrue(btnSearchBackView.parent === searchBarBoxView.parent)
    assertEquals(0, engine.browserPanel.paddingLeft)
    assertEquals(0, engine.browserPanel.paddingRight)
    assertTrue(searchHomeView.background is android.graphics.drawable.ColorDrawable)
    assertEquals(KeyboardPrefs.maxSafeAiHeightDp(ctx) + 112, KeyboardPrefs.maxSafeBrowserHeightDp(ctx))
    KeyboardPrefs.setBrowserHeightDp(ctx, 2000)
    assertTrue(KeyboardPrefs.getBrowserHeightDp(ctx) <= KeyboardPrefs.maxSafeBrowserHeightDp(ctx))

    // Reload, Copy, Dịch, and × should no longer be directly in the WebView top bar
    val webTopBarField = KeyboardBrowserPanel::class.java.getDeclaredField("webTopBar").apply { isAccessible = true }
    val webTopBar = webTopBarField.get(engine.featurePanels.browserPanel) as android.view.View
    assertNull(findButtonWithText(webTopBar, "Dịch"))
    assertNull(findViewByContentDesc(webTopBar, "Tải lại trang"))
    assertNull(findViewByContentDesc(webTopBar, "Sao chép liên kết"))

    // Open 3-dot overflow menu -> verify all 6 items (including Tải lại trang & Sao chép liên kết)
    val menuBtn = findViewByContentDesc(engine.browserPanel, "Menu trình duyệt")
    assertNotNull(menuBtn)
    menuBtn!!.performClick()

    val menuOverlayField = KeyboardBrowserPanel::class.java.getDeclaredField("menuOverlayContainer").apply { isAccessible = true }
    val menuOverlay = menuOverlayField.get(engine.featurePanels.browserPanel) as android.view.View
    assertEquals(android.view.View.VISIBLE, menuOverlay.visibility)

    val menuTexts = mutableListOf<String>()
    collectAllTexts(menuOverlay, menuTexts)
    assertTrue("Thẻ mới" in menuTexts)
    assertTrue("Thu phóng" in menuTexts)
    assertTrue("Dịch" in menuTexts)
    assertTrue("Trang cho máy tính" in menuTexts)
    assertTrue("Tải lại trang" in menuTexts)
    assertTrue("Sao chép liên kết" in menuTexts)

    // Click Copy link inside 3-dot menu
    val copyBtn = findViewByContentDesc(menuOverlay, "Sao chép liên kết")
    assertNotNull(copyBtn)
    copyBtn!!.performClick()
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    assertEquals("https://wikipedia.org", cm.primaryClip?.getItemAt(0)?.text?.toString())
    assertEquals(android.view.View.GONE, menuOverlay.visibility)

    // Click Reload inside 3-dot menu
    menuBtn.performClick()
    val reloadBtn = findViewByContentDesc(menuOverlay, "Tải lại trang")
    assertNotNull(reloadBtn)
    reloadBtn!!.performClick()
    assertEquals(android.view.View.GONE, menuOverlay.visibility)

    // Reopen 3-dot menu and toggle Translate
    menuBtn.performClick()
    val menuTranslateRowField = KeyboardBrowserPanel::class.java.getDeclaredField("menuTranslateRow").apply { isAccessible = true }
    val menuTranslateRow = menuTranslateRowField.get(engine.featurePanels.browserPanel) as android.view.View
    menuTranslateRow.performClick()
    assertTrue(BrowserStore.isGoogleTranslateUrl(BrowserStore.getSessionState(ctx).lastUrl))
    assertEquals(android.view.View.GONE, menuOverlay.visibility)

    // Reopen 3-dot menu -> Translate item now shows "Trang gốc" -> click to revert
    menuBtn.performClick()
    val menuTextsAfterTranslate = mutableListOf<String>()
    collectAllTexts(menuOverlay, menuTextsAfterTranslate)
    assertTrue("Trang gốc" in menuTextsAfterTranslate)
    menuTranslateRow.performClick()
    assertEquals("https://wikipedia.org", BrowserStore.getSessionState(ctx).lastUrl)

    // Test Zoom bar via 3-dot menu ("Thu phóng") -> adjusts textZoom (Chrome-style text size)
    menuBtn.performClick()
    val menuZoomTextField = KeyboardBrowserPanel::class.java.getDeclaredField("menuZoomText").apply { isAccessible = true }
    val menuZoomRow = (menuZoomTextField.get(engine.featurePanels.browserPanel) as android.view.View).parent as android.view.View
    menuZoomRow.performClick()

    val zoomBarField = KeyboardBrowserPanel::class.java.getDeclaredField("zoomControlBar").apply { isAccessible = true }
    val zoomBar = zoomBarField.get(engine.featurePanels.browserPanel) as android.view.View
    assertEquals(android.view.View.VISIBLE, zoomBar.visibility)

    val zoomInBtn = findViewByContentDesc(zoomBar, "Phóng to cỡ web")!!
    val zoomOutBtn = findViewByContentDesc(zoomBar, "Thu nhỏ cỡ web")!!
    val zoomResetBtn = findViewByContentDesc(zoomBar, "Đặt lại cỡ web 100%")!!
    assertEquals(100, BrowserStore.getTextZoomPct(ctx))
    zoomInBtn.performClick()
    assertEquals(110, BrowserStore.getTextZoomPct(ctx))
    zoomOutBtn.performClick()
    assertEquals(100, BrowserStore.getTextZoomPct(ctx))
    zoomInBtn.performClick()
    zoomInBtn.performClick()
    assertEquals(120, BrowserStore.getTextZoomPct(ctx))
    zoomResetBtn.performClick()
    assertEquals(100, BrowserStore.getTextZoomPct(ctx))

    // Test Desktop site toggle ("Trang cho máy tính")
    menuBtn.performClick()
    val menuDesktopTextField = KeyboardBrowserPanel::class.java.getDeclaredField("menuDesktopText").apply { isAccessible = true }
    val menuDesktopRow = (menuDesktopTextField.get(engine.featurePanels.browserPanel) as android.view.View).parent as android.view.View
    val menuDesktopCheckField = KeyboardBrowserPanel::class.java.getDeclaredField("menuDesktopCheck").apply { isAccessible = true }
    val menuDesktopCheck = menuDesktopCheckField.get(engine.featurePanels.browserPanel) as android.view.View
    assertEquals(android.view.View.GONE, menuDesktopCheck.visibility)
    menuDesktopRow.performClick()
    menuBtn.performClick()
    assertEquals(android.view.View.VISIBLE, menuDesktopCheck.visibility)
    menuOverlay.performClick()
    assertEquals(android.view.View.GONE, menuOverlay.visibility)

    // Test Multi-tab creation ("Thẻ mới"), All Tabs switcher ([N]), and closing tabs
    assertEquals(1, engine.featurePanels.browserPanel.getTabCount())
    menuBtn.performClick()
    val menuNewTabTextField = KeyboardBrowserPanel::class.java.getDeclaredField("menuNewTabText").apply { isAccessible = true }
    val menuNewTabRow = (menuNewTabTextField.get(engine.featurePanels.browserPanel) as android.view.View).parent as android.view.View
    menuNewTabRow.performClick()
    assertEquals(2, engine.featurePanels.browserPanel.getTabCount())
    assertEquals(KeyboardBrowserPanel.SubView.SEARCH_HOME, engine.featurePanels.browserPanel.currentSubView)

    val viewTabsBtn = findViewByContentDesc(engine.browserPanel, "Xem các thẻ")
    assertNotNull(viewTabsBtn)
    viewTabsBtn!!.performClick()
    assertEquals(KeyboardBrowserPanel.SubView.TABS, engine.featurePanels.browserPanel.currentSubView)

    val closeTab2Btn = findViewByContentDesc(engine.browserPanel, "Đóng thẻ 2")
    assertNotNull(closeTab2Btn)
    closeTab2Btn!!.performClick()
    assertEquals(1, engine.featurePanels.browserPanel.getTabCount())

    // Test Home icon on WebView toolbar returns to SEARCH_HOME cleanly
    val webTabsBtn = findViewByContentDesc(engine.browserPanel, "Các thẻ đang mở")
    assertNotNull(webTabsBtn)
    val tabsBackBtn = findViewByContentDesc(engine.browserPanel, "Quay lại thẻ")
    tabsBackBtn?.performClick()
    assertEquals(KeyboardBrowserPanel.SubView.WEB_VIEW, engine.featurePanels.browserPanel.currentSubView)

    val homeBtn = findViewByContentDesc(engine.browserPanel, "Trang tìm kiếm")
    assertNotNull(homeBtn)
    homeBtn!!.performClick()
    assertEquals(KeyboardBrowserPanel.SubView.SEARCH_HOME, engine.featurePanels.browserPanel.currentSubView)
    assertEquals(KeyboardFeaturePanels.PanelMode.BROWSER, engine.getActiveTopPanel())

    // Draw all new Chrome-style browser icons & tab count drawable cleanly
    val bmp = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    listOf(
      GboardIcons.Type.BROWSER,
      GboardIcons.Type.HOME,
      GboardIcons.Type.MORE_VERT,
      GboardIcons.Type.NEW_TAB,
      GboardIcons.Type.ZOOM_IN_MAGNIFIER,
      GboardIcons.Type.DESKTOP_SITE
    ).forEach { iconType ->
      val d = GboardIcons.drawable(iconType, Color.WHITE, 48)
      d.setBounds(0, 0, 48, 48)
      d.draw(canvas)
    }
    val tabDrawable = GboardIcons.tabCountDrawable(12, Color.WHITE, 48)
    tabDrawable.setBounds(0, 0, 48, 48)
    tabDrawable.draw(canvas)

    imeCtrl.destroy()
  }

  @Test
  fun `language feature shows Ngon ngu icon opens Tieng Viet English picker and switches mode`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    KeyboardPrefs.setVietnameseEnabled(ctx, true)

    val desc = KeyboardFeaturePanels.descriptorFor("vi_en")
    assertNotNull(desc)
    assertEquals("Ngôn ngữ", desc!!.hubLabel)
    assertEquals(GboardIcons.Type.LANGUAGE, desc.iconType)

    // Verify new LANGUAGE vector icon draws cleanly
    val bmp = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    val langDrawable = GboardIcons.drawable(GboardIcons.Type.LANGUAGE, Color.WHITE, 48)
    langDrawable.setBounds(0, 0, 48, 48)
    langDrawable.draw(canvas)

    val imeCtrl = Robolectric.buildService(KeyboardService::class.java)
    val ime = imeCtrl.create().get()
    ime.onCreateInputView()
    val engine = ime.engine

    assertTrue(engine.isVietnameseMode())

    // Opening Hub grid shows "Ngôn ngữ" tile and tapping triggers Language picker panel
    engine.onOpenPanel(KeyboardFeaturePanels.PanelMode.HUB_GRID)
    val hubTile = findViewByContentDesc(engine.hubPanel, "Ngôn ngữ")
    assertNotNull(hubTile)

    engine.featurePanels.triggerFeatureAction("vi_en")
    assertEquals(KeyboardFeaturePanels.PanelMode.LANGUAGE, engine.getActiveLowerPanel())
    assertEquals(android.view.View.VISIBLE, engine.languagePanel.visibility)

    // Select English card -> turns off Vietnamese mode and closes panel
    val enCard = findViewByContentDesc(engine.languagePanel, "English")
    assertNotNull(enCard)
    enCard!!.performClick()
    assertFalse(engine.isVietnameseMode())
    assertEquals(KeyboardFeaturePanels.PanelMode.NONE, engine.getActiveLowerPanel())
    assertEquals(android.view.View.GONE, engine.languagePanel.visibility)

    // Reopen Language picker and select Tiếng Việt -> restores Vietnamese mode
    engine.featurePanels.triggerFeatureAction("vi_en")
    assertEquals(KeyboardFeaturePanels.PanelMode.LANGUAGE, engine.getActiveLowerPanel())
    val viCard = findViewByContentDesc(engine.languagePanel, "Tiếng Việt")
    assertNotNull(viCard)
    viCard!!.performClick()
    assertTrue(engine.isVietnameseMode())
    assertEquals(KeyboardFeaturePanels.PanelMode.NONE, engine.getActiveLowerPanel())

    imeCtrl.destroy()
  }

  @Test
  fun `hub 4-square tiles highlight active app panels and tapping again closes them`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    KeyboardPrefs.setToolbarItems(ctx, listOf("emoji", "clipboard", "settings", "sound_haptic"))
    KeyboardPrefs.setRightQuickPinItem(ctx, "")

    val imeCtrl = Robolectric.buildService(KeyboardService::class.java)
    val ime = imeCtrl.create().get()
    ime.onCreateInputView()
    val engine = ime.engine

    val topPanelCases = listOf(
      "ai" to KeyboardFeaturePanels.PanelMode.AI_CHAT,
      "translate" to KeyboardFeaturePanels.PanelMode.TRANSLATE,
      "notebook" to KeyboardFeaturePanels.PanelMode.NOTEBOOK,
      "browser" to KeyboardFeaturePanels.PanelMode.BROWSER
    )

    for ((featureId, mode) in topPanelCases) {
      // Open Hub and activate feature from Hub
      engine.onOpenPanel(KeyboardFeaturePanels.PanelMode.HUB_GRID)
      engine.featurePanels.triggerFeatureAction(featureId)
      assertEquals(mode, engine.getActiveTopPanel())

      // Reopen Hub while top panel stays open -> active tile reports active and lights up
      engine.onOpenPanel(KeyboardFeaturePanels.PanelMode.HUB_GRID)
      assertEquals(mode, engine.getActiveTopPanel())
      assertEquals(KeyboardFeaturePanels.PanelMode.HUB_GRID, engine.getActiveLowerPanel())
      assertTrue(engine.featurePanels.isFeatureCurrentlyActive(featureId))

      // Tap the same tile again inside Hub -> turns off the active top panel
      engine.featurePanels.triggerFeatureAction(featureId)
      assertEquals(KeyboardFeaturePanels.PanelMode.NONE, engine.getActiveTopPanel())
      assertFalse(engine.featurePanels.isFeatureCurrentlyActive(featureId))
    }

    // Also verify number_row toggles active state cleanly inside Hub
    val initialNumRow = engine.isShowNumberRow()
    engine.onOpenPanel(KeyboardFeaturePanels.PanelMode.HUB_GRID)
    assertEquals(initialNumRow, engine.featurePanels.isFeatureCurrentlyActive("number_row"))
    engine.featurePanels.triggerFeatureAction("number_row")
    assertEquals(!initialNumRow, engine.isShowNumberRow())
    assertEquals(!initialNumRow, engine.featurePanels.isFeatureCurrentlyActive("number_row"))

    imeCtrl.destroy()
  }

  @Test
  fun `exiting lower sub-panels opened from Hub steps back to Hub before returning to main keyboard`() {
    val imeCtrl = Robolectric.buildService(KeyboardService::class.java)
    val ime = imeCtrl.create().get()
    ime.onCreateInputView()
    val engine = ime.engine

    val subPanelsFromHub = listOf(
      "vi_en" to KeyboardFeaturePanels.PanelMode.LANGUAGE,
      "clipboard" to KeyboardFeaturePanels.PanelMode.CLIPBOARD,
      "text_edit" to KeyboardFeaturePanels.PanelMode.TEXT_EDIT,
      "mode" to KeyboardFeaturePanels.PanelMode.MODE,
      "emoji" to KeyboardFeaturePanels.PanelMode.EMOJI,
      "sound_haptic" to KeyboardFeaturePanels.PanelMode.SOUND_HAPTIC,
      "font_size" to KeyboardFeaturePanels.PanelMode.FONT_SIZE,
      "resize" to KeyboardFeaturePanels.PanelMode.RESIZE
    )

    for ((featureId, expectedMode) in subPanelsFromHub) {
      // 1. Open Hub -> tap sub-panel
      engine.onOpenPanel(KeyboardFeaturePanels.PanelMode.HUB_GRID)
      engine.featurePanels.triggerFeatureAction(featureId)
      assertEquals(expectedMode, engine.getActiveLowerPanel())

      // 2. Exit once -> returns to HUB_GRID (not main keyboard)
      engine.onCloseLowerPanel()
      assertEquals(KeyboardFeaturePanels.PanelMode.HUB_GRID, engine.getActiveLowerPanel())
      assertEquals(android.view.View.VISIBLE, engine.hubPanel.visibility)

      // 3. Exit second time from Hub -> returns to main keyboard
      engine.onCloseLowerPanel()
      assertEquals(KeyboardFeaturePanels.PanelMode.NONE, engine.getActiveLowerPanel())
      assertEquals(android.view.View.GONE, engine.hubPanel.visibility)

      // 4. Direct open without Hub -> exiting once closes directly to main keyboard
      engine.featurePanels.triggerFeatureAction(featureId)
      assertEquals(expectedMode, engine.getActiveLowerPanel())
      engine.onCloseLowerPanel()
      assertEquals(KeyboardFeaturePanels.PanelMode.NONE, engine.getActiveLowerPanel())
    }

    imeCtrl.destroy()
  }

  @Test
  fun `top left arrow exits and turns off Gemini Browser and Notebook panels`() {
    val imeCtrl = Robolectric.buildService(KeyboardService::class.java)
    val ime = imeCtrl.create().get()
    ime.onCreateInputView()
    val engine = ime.engine

    // 1. Gemini: CHAT left button opens OVERVIEW ("Đoạn chat"), OVERVIEW '<' closes Gemini, SETTINGS '<' returns
    val aiPanel = engine.featurePanels.aiPanel
    val aiBackBtnField = KeyboardAiPanel::class.java.getDeclaredField("btnBackHeader").apply { isAccessible = true }
    val aiBackBtn = aiBackBtnField.get(aiPanel) as android.view.View

    engine.onOpenPanel(KeyboardFeaturePanels.PanelMode.AI_CHAT)
    assertEquals("Đoạn chat", aiBackBtn.contentDescription?.toString())
    aiBackBtn.performClick()
    assertEquals(KeyboardAiPanel.SubView.OVERVIEW, aiPanel.currentSubView)
    assertEquals("Đóng Gemini", aiBackBtn.contentDescription?.toString())
    aiBackBtn.performClick()
    assertEquals(KeyboardFeaturePanels.PanelMode.NONE, engine.getActiveTopPanel())
    assertEquals(android.view.View.GONE, engine.aiPanel.visibility)

    engine.onOpenPanel(KeyboardFeaturePanels.PanelMode.AI_CHAT)
    aiPanel.switchSubView(KeyboardAiPanel.SubView.SETTINGS)
    assertEquals("Quay lại", aiBackBtn.contentDescription?.toString())
    aiBackBtn.performClick()
    assertEquals(KeyboardAiPanel.SubView.CHAT, aiPanel.currentSubView)
    assertEquals(KeyboardFeaturePanels.PanelMode.AI_CHAT, engine.getActiveTopPanel())

    // 2. Browser: Home icon in WEB_VIEW returns to SEARCH_HOME; arrow on SEARCH_HOME closes Browser
    engine.onOpenPanel(KeyboardFeaturePanels.PanelMode.BROWSER)
    engine.featurePanels.browserPanel.searchBuffer.setText("example.com")
    engine.featurePanels.handleInlineEnter(KeyboardFeaturePanels.InputTarget.INLINE_BROWSER)
    assertEquals(KeyboardBrowserPanel.SubView.WEB_VIEW, engine.featurePanels.browserPanel.currentSubView)

    val btnWebHomeField = KeyboardBrowserPanel::class.java.getDeclaredField("btnWebHome").apply { isAccessible = true }
    val btnWebHome = btnWebHomeField.get(engine.featurePanels.browserPanel) as android.view.View
    btnWebHome.performClick()
    assertEquals(KeyboardBrowserPanel.SubView.SEARCH_HOME, engine.featurePanels.browserPanel.currentSubView)
    assertEquals(KeyboardFeaturePanels.PanelMode.BROWSER, engine.getActiveTopPanel())

    val btnSearchBackField = KeyboardBrowserPanel::class.java.getDeclaredField("btnSearchBack").apply { isAccessible = true }
    val btnSearchBack = btnSearchBackField.get(engine.featurePanels.browserPanel) as android.view.View
    btnSearchBack.performClick()
    assertEquals(KeyboardFeaturePanels.PanelMode.NONE, engine.getActiveTopPanel())
    assertEquals(android.view.View.GONE, engine.browserPanel.visibility)

    // 3. NotebookLM: arrow closes Notebook panel cleanly
    engine.onOpenPanel(KeyboardFeaturePanels.PanelMode.NOTEBOOK)
    assertEquals(KeyboardFeaturePanels.PanelMode.NOTEBOOK, engine.getActiveTopPanel())
    val nbBackBtn = findViewByContentDesc(engine.notebookPanel, "Đóng NotebookLM")
    assertNotNull(nbBackBtn)
    nbBackBtn!!.performClick()
    assertEquals(KeyboardFeaturePanels.PanelMode.NONE, engine.getActiveTopPanel())
    assertEquals(android.view.View.GONE, engine.notebookPanel.visibility)

    imeCtrl.destroy()
  }

  @Test
  fun `touch copy HUD keeps Cancel button unclipped even with long status text on narrow screen`() {
    val a11yCtrl = Robolectric.buildService(TouchCopyAccessibilityService::class.java)
    val a11y = a11yCtrl.create().get()
    a11y.javaClass.superclass!!.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(a11y)

    val buildHudMethod = TouchCopyAccessibilityService::class.java.getDeclaredMethod("buildHudPill").apply { isAccessible = true }
    val hud = buildHudMethod.invoke(a11y) as android.widget.LinearLayout

    val statusField = TouchCopyAccessibilityService::class.java.getDeclaredField("hudStatusLabel").apply { isAccessible = true }
    val statusTv = statusField.get(a11y) as android.widget.TextView
    statusTv.text = "Đã bắt: Đây là một đoạn văn bản rất dài để kiểm tra nút Huỷ không bị đẩy ra ngoài"

    val widthSpec = android.view.View.MeasureSpec.makeMeasureSpec(340, android.view.View.MeasureSpec.EXACTLY)
    val heightSpec = android.view.View.MeasureSpec.makeMeasureSpec(200, android.view.View.MeasureSpec.AT_MOST)
    hud.measure(widthSpec, heightSpec)
    hud.layout(0, 0, hud.measuredWidth, hud.measuredHeight)

    val cancelBtn = findButtonWithText(hud, "Huỷ")
    val scanAllBtn = findButtonWithText(hud, "Quét hết")
    assertNotNull(cancelBtn)
    assertNotNull(scanAllBtn)
    assertEquals(android.view.View.VISIBLE, cancelBtn!!.visibility)
    assertTrue(cancelBtn.measuredWidth >= 46)
    assertTrue(cancelBtn.right <= hud.measuredWidth)
    assertTrue(scanAllBtn!!.measuredWidth > 0)

    a11yCtrl.destroy()
  }

  @Test
  fun `gemini overview hides empty draft cards and shows single empty state line`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    AiChatStore.loadAll(ctx).forEach { AiChatStore.deleteConversation(ctx, it.id) }

    val imeCtrl = Robolectric.buildService(KeyboardService::class.java)
    val ime = imeCtrl.create().get()
    ime.onCreateInputView()
    val engine = ime.engine
    val aiPanel = engine.featurePanels.aiPanel

    engine.onOpenPanel(KeyboardFeaturePanels.PanelMode.AI_CHAT)
    aiPanel.switchSubView(KeyboardAiPanel.SubView.OVERVIEW)

    val overviewField = KeyboardAiPanel::class.java.getDeclaredField("overviewContainer").apply { isAccessible = true }
    val overview = overviewField.get(aiPanel) as android.widget.LinearLayout
    val texts = mutableListOf<String>()
    collectAllTexts(overview, texts)
    assertTrue("Chưa có cuộc trò chuyện nào" in texts)
    assertFalse("Cuộc trò chuyện mới" in texts)

    // Once a message is appended, the conversation appears in OVERVIEW
    val active = AiChatStore.getOrCreateActiveConversation(ctx)
    AiChatStore.appendMessage(ctx, active.id, AiChatMessage(role = "user", text = "Xin chào Gemini"))
    aiPanel.switchSubView(KeyboardAiPanel.SubView.OVERVIEW)

    texts.clear()
    collectAllTexts(overview, texts)
    assertFalse("Chưa có cuộc trò chuyện nào" in texts)
    assertTrue("Xin chào Gemini" in texts)

    imeCtrl.destroy()
  }

  @Test
  fun `keyboard container never applies rounded outer corners across modes or bottom offsets`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    KeyboardPrefs.resetKeyboardGeometry(ctx)
    KeyboardPrefs.setKeyboardMode(ctx, KeyboardPrefs.MODE_STANDARD)
    KeyboardPrefs.setKeyboardBottomOffsetDp(ctx, 14)

    val imeCtrl = Robolectric.buildService(KeyboardService::class.java)
    val ime = imeCtrl.create().get()
    ime.onCreateInputView()
    val engine = ime.engine

    fun assertNoRoundedBackground(view: android.view.View?) {
      val bg = view?.background ?: return
      if (bg is android.graphics.drawable.GradientDrawable) {
        assertEquals(0f, bg.cornerRadius, 0.01f)
      }
    }

    assertNoRoundedBackground(engine.rootContainer)
    assertNoRoundedBackground(engine.keyboardBodyStack)

    engine.onOpenPanel(KeyboardFeaturePanels.PanelMode.RESIZE)
    assertNoRoundedBackground(engine.keyboardBodyStack)
    assertNoRoundedBackground(engine.resizeOverlayView)

    engine.onCloseLowerPanel()
    engine.onKeyboardModeChanged(KeyboardPrefs.MODE_ONE_HANDED)
    assertNoRoundedBackground(engine.keyboardBodyStack)

    engine.onKeyboardModeChanged(KeyboardPrefs.MODE_FLOATING)
    assertNoRoundedBackground(engine.keyboardBodyStack)

    val symKey = findViewByContentDesc(engine.keyboardDeckContainer, "?123")
    assertNotNull(symKey)
    assertEquals(0f, symKey!!.elevation, 0.01f)
    assertEquals(0f, symKey.translationZ, 0.01f)
    assertNull(symKey.stateListAnimator)

    KeyboardPrefs.resetKeyboardGeometry(ctx)
    KeyboardPrefs.setKeyboardMode(ctx, KeyboardPrefs.MODE_STANDARD)
    imeCtrl.destroy()
  }

  @Test
  fun `browser gemini and notebook panels match exact total height and back button alignment`() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    KeyboardPrefs.setAiHeightDp(ctx, 140)
    assertEquals(140 + 112, KeyboardPrefs.getBrowserHeightDp(ctx))

    val imeCtrl = Robolectric.buildService(KeyboardService::class.java)
    val ime = imeCtrl.create().get()
    ime.onCreateInputView()
    val engine = ime.engine

    fun measureAndLayoutPanel(panel: android.view.View) {
      panel.measure(
        android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
        android.view.View.MeasureSpec.makeMeasureSpec(1800, android.view.View.MeasureSpec.AT_MOST)
      )
      panel.layout(0, 0, panel.measuredWidth, panel.measuredHeight)
    }

    engine.onOpenPanel(KeyboardFeaturePanels.PanelMode.AI_CHAT)
    measureAndLayoutPanel(engine.aiPanel)

    engine.onOpenPanel(KeyboardFeaturePanels.PanelMode.NOTEBOOK)
    measureAndLayoutPanel(engine.notebookPanel)

    engine.onOpenPanel(KeyboardFeaturePanels.PanelMode.BROWSER)
    measureAndLayoutPanel(engine.browserPanel)

    // Total panel heights match identically across Gemini, NotebookLM, and Browser
    assertEquals(engine.aiPanel.measuredHeight, engine.notebookPanel.measuredHeight)
    assertEquals(engine.aiPanel.measuredHeight, engine.browserPanel.measuredHeight)

    // Resizing Browser height stays synced with Gemini & NotebookLM
    KeyboardPrefs.setBrowserHeightDp(ctx, 165 + 112)
    assertEquals(165, KeyboardPrefs.getAiHeightDp(ctx))
    engine.onOpenPanel(KeyboardFeaturePanels.PanelMode.AI_CHAT)
    measureAndLayoutPanel(engine.aiPanel)
    engine.onOpenPanel(KeyboardFeaturePanels.PanelMode.BROWSER)
    measureAndLayoutPanel(engine.browserPanel)
    assertEquals(engine.aiPanel.measuredHeight, engine.browserPanel.measuredHeight)

    // Back chevron buttons ('<') in Gemini Overview, NotebookLM, and Browser share exact size & top/left screen coordinates
    engine.featurePanels.aiPanel.switchSubView(KeyboardAiPanel.SubView.OVERVIEW)
    measureAndLayoutPanel(engine.aiPanel)
    val geminiBack = findViewByContentDesc(engine.aiPanel, "Đóng Gemini")!!
    val notebookBack = findViewByContentDesc(engine.notebookPanel, "Đóng NotebookLM")!!
    val browserBack = findViewByContentDesc(engine.browserPanel, "Đóng trình duyệt")!!

    assertEquals(geminiBack.width, notebookBack.width)
    assertEquals(geminiBack.height, notebookBack.height)
    assertEquals(geminiBack.width, browserBack.width)
    assertEquals(geminiBack.height, browserBack.height)

    fun relToPanel(root: android.view.View, target: android.view.View): Pair<Int, Int> {
      var x = 0
      var y = 0
      var cur: android.view.View? = target
      while (cur != null && cur !== root) {
        x += cur.left
        y += cur.top
        cur = cur.parent as? android.view.View
      }
      return x to y
    }

    val geminiPos = relToPanel(engine.aiPanel, geminiBack)
    val notebookPos = relToPanel(engine.notebookPanel, notebookBack)
    val browserPos = relToPanel(engine.browserPanel, browserBack)
    assertEquals(geminiPos.first, notebookPos.first)
    assertEquals(geminiPos.second, notebookPos.second)
    assertEquals(geminiPos.first, browserPos.first)
    assertEquals(geminiPos.second, browserPos.second)

    imeCtrl.destroy()
  }

  private fun collectAllTexts(root: android.view.View, out: MutableList<String>) {
    if (root is android.widget.TextView && root.text != null) {
      out.add(root.text.toString())
    }
    if (root is android.view.ViewGroup) {
      for (i in 0 until root.childCount) {
        collectAllTexts(root.getChildAt(i), out)
      }
    }
  }

  private fun findViewByContentDesc(root: android.view.View, desc: String): android.view.View? {
    if (desc == root.contentDescription?.toString()) return root
    if (root is android.view.ViewGroup) {
      for (i in 0 until root.childCount) {
        findViewByContentDesc(root.getChildAt(i), desc)?.let { return it }
      }
    }
    return null
  }

  private fun findButtonWithText(root: android.view.View, text: String): android.widget.Button? {
    if (root is android.widget.Button && root.text?.toString() == text) return root
    if (root is android.view.ViewGroup) {
      for (i in 0 until root.childCount) {
        findButtonWithText(root.getChildAt(i), text)?.let { return it }
      }
    }
    return null
  }
}
