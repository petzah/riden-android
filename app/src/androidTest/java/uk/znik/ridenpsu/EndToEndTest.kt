package uk.znik.ridenpsu

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import uk.znik.ridenpsu.data.Device
import uk.znik.ridenpsu.net.Address
import uk.znik.ridenpsu.net.Preset
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The app against the simulated dongle of petzah/esp32s3-riden (the real firmware code and a simulated RD6030
 * with 10 ohm on its output). Start it there with tests/ha, then:
 *
 *   am instrument ... -e dongle 10.0.2.2:18080 [-e password secret]
 *
 * Over HTTPS, with tools/tls_proxy.py: -e dongle https://10.0.2.2:18443, and -e impostor https://10.0.2.2:18444 for the
 * same dongle with another certificate.
 *
 * Never point it at a real PSU: it switches the output on.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class EndToEndTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val arguments = InstrumentationRegistry.getArguments()
    private val dongle: String? = arguments.getString("dongle")
    private val password: String? = arguments.getString("password")
    private val impostor: String? = arguments.getString("impostor")

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .grantRuntimePermission(context.packageName, "android.permission.ACCESS_LOCAL_NETWORK")
        (context as App).devices.run { all.value.forEach { remove(it.name) } }
    }

    /** Output off, keypad in use. */
    private fun resetPsu() {
        val app = ApplicationProvider.getApplicationContext<App>()
        val client = app.client(Address.parse(dongle!!)!!, password)
        runBlocking {
            client.setRemoteControl(true)
            delay(2_000)
            client.setOutput(false)
            client.savePreset(Preset(3, 5.0, 1.0, 6.0, 2.0))
            client.recallPreset(1)
            delay(1_000)
            client.setVoltage(12.0)
            client.setCurrent(1.0)
            delay(1_000)
            client.setRemoteControl(false)
            delay(1_000)
        }
    }

    private fun waitFor(matcher: SemanticsMatcher) = try {
        compose.waitUntilAtLeastOneExists(matcher, 15_000)
    } catch (e: ComposeTimeoutException) {
        val texts = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes()
            .map { it.config[SemanticsProperties.Text].joinToString() }
        throw AssertionError("not found: ${matcher.description}; on the screen: $texts", e)
    }

    private fun waitFor(text: String) = waitFor(hasText(text, substring = true))

    @Test fun refusesAnotherCertificate() {
        assumeNotNull(dongle, impostor)
        val app = ApplicationProvider.getApplicationContext<App>()
        ActivityScenario.launch(MainActivity::class.java).use {
            // Added as it is, then something else answers at its address.
            val (address, authority) = runBlocking { app.secure(Address.parse(dongle!!)!!)!! }
            val name = runBlocking { app.client(address, password).info() }.dongle.name
            val other = Address.parse(impostor!!)!!
            app.devices.save(Device(name, "My PSU", other.host, other.port, null, true, authority.key))
            waitFor("My PSU")
            compose.onNodeWithText("My PSU").performSemanticsAction(SemanticsActions.OnClick)
            waitFor("different certificate")
            compose.onNodeWithTag("output").assertDoesNotExist()
            // The right one again.
            app.devices.save(app.devices.find(name)!!.copy(port = address.port))
            waitFor("Riden RD6030")
        }
    }

    @Test fun controlsThePsu() {
        assumeNotNull(dongle)
        resetPsu()
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithTag("add").press()
            compose.onNodeWithTag("address").performTextInput(dongle!!)
            compose.onNodeWithTag("connect").press()
            if (password != null) {
                waitFor(hasTestTag("password") and hasSetTextAction())
                compose.onNodeWithTag("password").performTextInput("wrong$password")
                compose.onNodeWithTag("login").press()
                waitFor("Wrong password")
                compose.onNodeWithTag("password").performTextReplacement(password)
                compose.onNodeWithTag("login").press()
            }

            // Released at first: nothing can be switched.
            waitFor("keypad is in use")
            compose.onNodeWithTag("output").assertIsNotEnabled()
            compose.onNodeWithTag("take over").press()
            waitFor("OUTPUT O")
            waitFor("Riden RD6030")

            setTo("set voltage", "5,1")
            waitFor("5.10\u00A0V")
            setTo("set current", "2")
            waitFor("2.00\u00A0A")

            // 10 ohm at 5.1 V: constant voltage.
            compose.onNodeWithTag("output").press()
            waitFor("5.10\u00A0V, at most 2.00\u00A0A")
            compose.onNodeWithTag("confirm").press()
            waitFor("OUTPUT ON")
            waitFor(hasTestTag("mode") and hasText("CV"))
            waitFor("0.51")

            // 0.2 A at 10 ohm: constant current.
            setTo("set current", "0.2")
            waitFor(hasTestTag("mode") and hasText("CC"))

            // Off without a question.
            compose.onNodeWithTag("output").press()
            waitFor("OUTPUT OFF")

            compose.onNodeWithText("Presets").press()
            waitFor("M3")
            compose.onNodeWithTag("edit 3").press()
            compose.onNodeWithTag("preset voltage").performTextReplacement("3.3")
            compose.onNodeWithTag("save").press()
            waitFor("3.30\u00A0V")
            compose.onNodeWithTag("recall 3").press()
            waitFor(hasText("Active"))

            compose.onNodeWithText("Charts").press()
            waitFor("Power")
            compose.onNodeWithText("Settings").press()
            waitFor("Buzzer")
            waitFor(if (dongle.startsWith("https:")) "Encrypted (HTTPS)" else "Not encrypted (HTTP)")

            compose.onNodeWithText("Control").press()
            compose.onNodeWithTag("release").press()
            waitFor("keypad is in use")
        }
    }

    /** Announces what a dongle announces, and other ESPHome devices, and expects only the dongle in the list. */
    @Test fun findsDongleOverMdns() {
        val nsd = ApplicationProvider.getApplicationContext<Context>().getSystemService(NsdManager::class.java)
        val listeners = listOf(
            Triple("riden-a1b2c3", "petzah.esp32s3-riden", "Riden PSU a1b2c3"),
            Triple("kitchen", "acme.lamp", "Kitchen lamp"),
        ).map { (name, project, label) ->
            val service = NsdServiceInfo().apply {
                serviceName = name
                serviceType = "_esphomelib._tcp"
                port = 6053
                setAttribute("project_name", project)
                setAttribute("project_version", "2.6.2")
                setAttribute("friendly_name", label)
            }
            object : NsdManager.RegistrationListener {
                override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) = Unit
                override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) = Unit
                override fun onServiceRegistered(info: NsdServiceInfo) = Unit
                override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            }.also { nsd.registerService(service, NsdManager.PROTOCOL_DNS_SD, it) }
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                waitFor("Riden PSU a1b2c3")
                // Real dongles on this network may be listed as well.
                compose.onNode(hasText("Riden PSU a1b2c3") and hasText("v2.6.2", substring = true)).assertExists()
                compose.onNodeWithText("Kitchen lamp").assertDoesNotExist()
            }
        } finally {
            listeners.forEach(nsd::unregisterService)
        }
    }

    /** Without coordinates: the keyboard, coming and going, moves things between finding a button and touching it. */
    private fun SemanticsNodeInteraction.press() {
        // Commands lock the buttons until the PSU has confirmed them.
        compose.waitUntil(10_000) { SemanticsProperties.Disabled !in fetchSemanticsNode().config }
        performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    private fun setTo(row: String, value: String) {
        waitFor(hasTestTag(row))
        compose.onNodeWithTag(row).press()
        compose.onNodeWithTag("value").performTextReplacement(value)
        compose.onNodeWithTag("set").press()
    }
}
