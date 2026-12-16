package com.chitieu.app.data

import androidx.test.core.app.ApplicationProvider
import com.chitieu.app.notify.TextImport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TextImportTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()

    /** Các khẳng định dùng chuỗi gốc tiếng Việt (Robolectric mặc định en-US). */
    @Before fun vietnamese() = com.chitieu.app.I18n.apply(ctx, "vi")

    @Test fun sharedSberSmsBecomesPendingOnce() = runBlocking {
        AppSettings.updateAutoAdd(false)
        val sms = "MIR-1234 15:20 Покупка 450р PYATEROCHKA Баланс: 12 345.67р"
        val msg = TextImport.import(ctx, sms)
        assertTrue(msg, msg.contains("chi"))
        val p = Repository.get(ctx).pendings().single()
        assertEquals(450_00L, p.amount)
        assertEquals(TxType.EXPENSE, p.type)
        assertEquals("Nội dung này vừa được thêm rồi", TextImport.import(ctx, sms))
        assertTrue(TextImport.import(ctx, "Привет, как дела?").startsWith("Không nhận diện"))
        assertTrue(TextImport.import(ctx, "  ").startsWith("Không có nội dung"))
    }
}
