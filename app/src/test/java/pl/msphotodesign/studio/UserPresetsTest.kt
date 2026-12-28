package pl.msphotodesign.studio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.msphotodesign.studio.data.BuiltInLooks
import pl.msphotodesign.studio.data.BwPreset
import pl.msphotodesign.studio.data.EditStyle
import pl.msphotodesign.studio.data.UserPreset
import pl.msphotodesign.studio.data.UserPresetCodec

class UserPresetsTest {

    @Test fun sliderStyleRoundTrip() {
        val p = UserPreset("up_1", "Mój „glow” ąęł", EditStyle.of(BwPreset.COLOR_WEDDING).copy(glow = 0.37f, temperature = -0.2f))
        assertEquals(p, UserPresetCodec.decode(UserPresetCodec.encode(p)))
    }

    @Test fun lookStyleRoundTripWithCurveHslAndGrade() {
        val style = EditStyle.of(BuiltInLooks.TRZCIONKA).copy(strength = 0.65f)
        val p = UserPreset("up_2", "Trzcionka 65%", style)
        assertEquals(p, UserPresetCodec.decode(UserPresetCodec.encode(p)))
    }

    @Test fun brokenInputGivesNull() {
        assertNull(UserPresetCodec.decode("to nie jest preset"))
        assertNull(UserPresetCodec.decode("id=1\nname=x\npreset=NIE_MA\n"))
    }
}
