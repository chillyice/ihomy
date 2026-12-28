package top.ihomy.app.nativeclient.features.kitchen

import org.junit.Assert.*
import org.junit.Test

class RecipeVoiceTest {
    @Test
    fun noisyModeRequiresAddressAndSuppressesUncertainOrRepeatedActions() {
        val filter = KitchenCommandFilter()
        fun hear(s: String, ms: Long = 0, score: Float? = null) = filter.accept(s, true, score, ms)
        listOf("下一步", "小厨不要下一步", "问小厨下一步", "小厨", "小厨计时1,5分钟").forEach { assertNull(hear(it)) }
        assertNull(hear("小厨下一步", score = 0.4f))
        assertEquals(CookAction.NEXT, hear("小 厨，下一步", score = 0f)?.action)
        assertNull(hear("小厨下1步", 1799))
        assertEquals(CookAction.NEXT, hear("小厨下一步", 1800)?.action)
        assertEquals(90, hear("小厨计时一分半", 1810)?.value)
        assertEquals(CookAction.MIC_OFF, hear("关闭语音", score = 0.1f)?.action)
        assertEquals(CookAction.NEXT, filter.accept("下一步", false, null, 1900)?.action)
    }

    @Test
    fun progressAndPreparationFollowTheCurrentStepAndTimerOwner() {
        for (text in listOf("我刚才做到哪一步了", "刚才我做到哪了", "做到哪儿了", "现在第几步了", "我做到哪里了"))
            assertEquals(CookAction.PROGRESS, KitchenCommandFilter().accept("小厨，$text？", true, null, 0)?.action)
        assertEquals(CookAction.PREPARE, cookCommand("接下来要准备哪些食材")?.action)
        assertEquals(CookAction.PREPARE, cookCommand("下一步准备什么")?.action)
        assertNull(cookCommand("不用告诉我做到哪了"))
        val steps = listOf(RecipeStep("煮开", timerSeconds = 90), RecipeStep("放入鸡蛋", ingredients =
            listOf(RecipeIngredient("鸡蛋", "2", "个"), RecipeIngredient("葱花", "少许"))))
        assertEquals("下一步准备鸡蛋2个、葱花少许", nextPreparation(steps[1]))
        assertNull(nextPreparation(null))
        assertNull(nextPreparation(steps[0]))
        assertEquals(listOf(0,15,15,30), listOf(29,30,59,60).map(::preparationLead))
        val progress = cookingProgress(steps, 1, 0, 25, false)
        assertTrue(progress.contains("第1步计时已暂停，还剩25秒"))
        assertTrue(progress.contains("第2步，共2步") && progress.contains("放入鸡蛋"))
        assertFalse(cookingProgress(steps, 0, 0, 28, true).contains("建议计时"))
        assertTrue(cookingProgress(steps, 0, 0, 0, false).contains("时间到"))
    }

    @Test
    fun questionAnswersDoNotConfuseRecipeTotalsAndStepAmounts() {
        val salt = RecipeIngredient("盐", "2", "克")
        val all = listOf(salt, RecipeIngredient("鸡蛋", "3", "个"), RecipeIngredient("油"))
        val steps = listOf(RecipeStep("拌匀", ingredients = listOf(salt.copy(quantity = "1"))),
            RecipeStep("放入鸡蛋", ingredients = listOf(salt.copy(quantity = "1"))))
        val answers = RecipeAnswers()
        fun ask(text: String, index: Int = 0): String {
            val command = KitchenCommandFilter().accept("小厨，$text", true, null, 0)!!
            assertEquals(CookAction.ASK, command.action)
            return answers.answer(command.question!!, steps, index, all)
        }
        assertEquals("本步用盐1克", ask("刚才说放多少盐？"))
        assertEquals("整道菜用盐2克", ask("那一共用多少呢"))
        assertEquals("盐，第1步用到，第2步用到", ask("那什么时候放"))
        assertEquals("鸡蛋在第2步的文字里提到", ask("鸡蛋什么时候放"))
        assertEquals("整道菜用鸡蛋3个", ask("需要几个鸡蛋"))
        assertTrue(ask("这一步加多少鸡蛋").startsWith("本步没写"))
        assertTrue(ask("油放多少").contains("没写"))
        assertTrue(ask("糖放多少").contains("没有找到"))
        assertTrue(ask("那放多少").contains("食材名"))
        assertTrue(ask("下一步怎么做").contains("放入鸡蛋"))
        assertEquals("已经是最后一步", ask("接下来做什么", 1))
        assertEquals(CookAction.NEXT, cookCommand("下一步")?.action)
    }

    @Test
    fun trialCountsAmbientWrongDurationAndTimeoutWithoutActing() {
        val next = CookCommand(CookAction.NEXT)
        val result = KitchenTrial().record(next).record(null).record(next).record(null).record(CookCommand(CookAction.START, 60))
        assertEquals(KitchenTrial(4, 1, 1, 1, 1), result)
        assertEquals(result, result.record(next))
        assertEquals(3, KitchenTrial().record(null).record(next).record(CookCommand(CookAction.INGREDIENTS))
            .record(CookCommand(CookAction.START, 180)).hits)
        assertNull(KitchenCommandFilter().accept("小厨下一步", true, null, 0, listOf("小厨不要下一步")))
    }

    @Test
    fun noisyAlternativesMustAgreeAndNeverOverrideTheSentence() {
        val filter = KitchenCommandFilter()
        fun hear(text: String, other: String, ms: Long = 0) = filter.accept(text, true, null, ms, listOf(other))
        for (text in listOf("下一步", "小厨不要下一步", "小厨下一步再放盐", "小初上一步"))
            assertNull(hear(text, "小厨下一步"))
        assertNull(hear("小厨计时三分钟", "小厨计时十分钟"))
        assertTrue(filter.retry)
        assertNull(hear("小厨下一步", "小厨上一步", 700))
        assertFalse(filter.retry)
        assertEquals(CookAction.NEXT, hear("小初下一步", "小厨下1步", 1500)?.action)
        assertNull(hear("小厨第三步", "小厨第四步", 8000))
        assertTrue(filter.retry)
        assertEquals(180, hear("小厨计时三分钟", "小厨计时3分钟", 9000)?.value)
        assertEquals(CookAction.MIC_OFF, hear("关闭语音", "小厨下一步")?.action)
    }

    @Test
    fun onlyAWholeCommandCanAct() {
        assertEquals(CookCommand(CookAction.NEXT), cookCommand("请，帮我 下一步！"))
        assertEquals(CookCommand(CookAction.PREVIOUS), cookCommand("回到上一步。"))
        assertEquals(CookCommand(CookAction.STEP, 23), cookCommand("跳到第二十三步"))
        assertEquals(CookCommand(CookAction.STEP, 8), cookCommand("第８步"))
        assertEquals(CookCommand(CookAction.REPEAT), cookCommand("再说一遍吧"))
        for (invalid in listOf("不要下一步", "下一步再放盐", "下一步上一步", "不用取消计时", "关闭", "第零步", "第几步",
            "计时1， 5分钟", "计时 １ ５ 分钟", "第1、 5步", "计时一分六十秒", "计时零分半", "计时半秒", "计时1440分半",
            "第十十步", "计时0秒", "计时1.5分钟", "计时1,5分钟", "计时1440分钟", "计时一秒后取消", "计时999999999秒", "暂停")) {
            assertNull(invalid, cookCommand(invalid))
        }
    }

    @Test
    fun supportsHandsFreeKitchenActions() {
        val actions = mapOf("读用料" to CookAction.INGREDIENTS, "全部用料" to CookAction.ALL,
            "播放原声" to CookAction.AUDIO, "播放视频" to CookAction.VIDEO, "语音帮助" to CookAction.HELP,
            "开始计时" to CookAction.START, "暂停计时" to CookAction.PAUSE, "继续计时" to CookAction.RESUME,
            "取消计时" to CookAction.CANCEL, "还剩多久" to CookAction.TIME, "知道了" to CookAction.ACK,
            "继续朗读" to CookAction.READ, "停止朗读" to CookAction.MUTE, "关闭语音" to CookAction.MIC_OFF)
        actions.forEach { (text, action) -> assertEquals(text, CookCommand(action), cookCommand(text)) }
        assertEquals(CookCommand(CookAction.START, 120), cookCommand("计时两分钟"))
        assertEquals(CookCommand(CookAction.START, 650), cookCommand("倒计时６５０秒钟"))
        assertEquals(CookCommand(CookAction.START, 600), cookCommand("开始计时十分钟"))
        assertEquals(CookCommand(CookAction.START, 30), cookCommand("计时半分钟"))
        assertEquals(CookCommand(CookAction.START, 90), cookCommand("倒计时一分半"))
        assertEquals(CookCommand(CookAction.START, 150), cookCommand("计时两分三十秒"))
        assertEquals(CookCommand(CookAction.START, 195), cookCommand("开始计时 3 分钟 15 秒钟"))
        assertEquals(CookCommand(CookAction.START, 86399), cookCommand("计时1439分59秒"))
    }

    @Test
    fun narratesThisStepWithItsOwnAmountsAndNeverReadsUrls() {
        val step = RecipeStep("翻炒。", heat = "LOW", timerSeconds = 3705, audioUrl = "/private/record.m4a",
            ingredients = listOf(RecipeIngredient("盐", "2", "克")))
        assertEquals("第2步，共4步。小火。本步用料，盐2克。翻炒。建议计时1小时1分钟45秒", spokenStep(step, 1, 4))
        assertEquals("全部用料，盐8克", spokenIngredients(listOf(RecipeIngredient("盐", "8", "克")), true))
        assertTrue(spokenStep(RecipeStep(audioUrl = "/files/me"), 0, 1).endsWith("请听原声"))
        assertTrue(spokenStep(RecipeStep(videoUrl = "/files/me"), 0, 1).endsWith("请看步骤视频"))
        assertEquals("0秒", spokenDuration(0))
    }

    @Test
    fun distinguishesRecognitionServiceFailureFromMissingAppPermission() {
        assertTrue(microphonePermissionHint(false).contains("单独朗读无需授权"))
        val serviceHint = microphonePermissionHint(true)
        assertTrue(serviceHint.contains("语音服务权限"))
        assertTrue(!serviceHint.contains("未授权"))
    }

    @Test
    fun timerCommandsDoNotToggleOrOverwriteAnExistingTimer() {
        fun timer(text: String, owner: Int = 0, left: Int = 61, running: Boolean = true) =
            timerReply(cookCommand(text)!!, 22, owner, left, running)
        assertEquals(22, timer("开始计时", -1, 0, false).seconds)
        assertEquals(180, timer("计时三分钟", -1, 0, false).seconds)
        assertNull(timer("开始计时").change)
        assertEquals("第1步计时还剩1分钟1秒", timer("计时三分钟").message)
        assertEquals(CookAction.PAUSE, timer("暂停计时").change)
        assertNull(timer("暂停计时", running = false).change)
        assertEquals(CookAction.RESUME, timer("继续计时", running = false).change)
        assertNull(timer("继续计时").change)
        assertNull(timer("知道了").change)
        assertEquals(CookAction.CANCEL, timer("知道了", 2, 0, false).change)
        assertEquals("第3步时间到", timer("还剩多久", 2, 0, false).message)
        assertEquals(CookAction.CANCEL, timer("取消计时").change)
    }
}
