package com.github.andreyasadchy.xtra.util.chat

import android.app.Application
import com.github.andreyasadchy.xtra.model.chat.ChatMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** Twitch's English USERNOTICE system-msg rebuilt in Russian from msg-id and msg-param tags. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], qualifiers = "ru")
@ConscryptMode(ConscryptMode.Mode.OFF)
class UserNoticeTextTest {

    private val context get() = RuntimeEnvironment.getApplication()

    private fun notice(irc: String): ChatMessage = ChatUtils.parseChatMessage(irc, userNotice = true)

    @Test
    fun `moderator anniversary is green-sword type and Russian`() {
        val message = notice("@display-name=mrsallyx;login=mrsallyx;msg-id=modiversary;msg-param-months=6;system-msg=mrsallyx\\shas\\sbeen\\sa\\smoderator\\sfor\\s6\\smonths! :tmi.twitch.tv USERNOTICE #chan :Я праздную")
        assertEquals("modiversary", UserNoticeText.type(message))
        assertEquals("mrsallyx является модератором уже 6 месяцев!", UserNoticeText.format(context, message))
    }

    @Test
    fun `an anniversary under another id is found by its text`() {
        val message = notice("@display-name=mrsallyx;login=mrsallyx;msg-id=somethingnew;system-msg=mrsallyx\\shas\\sbeen\\sa\\smoderator\\sfor\\s21\\smonths! :tmi.twitch.tv USERNOTICE #chan")
        assertEquals("modiversary", UserNoticeText.type(message))
        assertEquals("mrsallyx является модератором уже 21 месяц!", UserNoticeText.format(context, message))
    }

    @Test
    fun `resub with a shared streak`() {
        val message = notice("@display-name=Viewer;login=viewer;msg-id=resub;msg-param-cumulative-months=14;msg-param-streak-months=3;msg-param-should-share-streak=1;msg-param-sub-plan=1000;system-msg=x :tmi.twitch.tv USERNOTICE #chan :hi")
        assertEquals("Viewer оформляет подписку уровня 1. Подписка уже 14 месяцев! 3 месяца подряд!", UserNoticeText.format(context, message))
    }

    @Test
    fun `community gift with the gifter total`() {
        val message = notice("@display-name=Gifter;login=gifter;msg-id=submysterygift;msg-param-mass-gift-count=5;msg-param-sender-count=25;msg-param-sub-plan=2000;system-msg=x :tmi.twitch.tv USERNOTICE #chan")
        assertEquals("Gifter дарит сообществу 5 подписок уровня 2! Всего подарено на канале: 25.", UserNoticeText.format(context, message))
    }

    @Test
    fun `raid, watch streak and new chatter`() {
        assertEquals(
            "Raider устраивает рейд: ${java.text.NumberFormat.getIntegerInstance().format(1234)} зрителя!",
            UserNoticeText.format(context, notice("@display-name=Raider;login=raider;msg-id=raid;msg-param-displayName=Raider;msg-param-viewerCount=1234;system-msg=x :tmi.twitch.tv USERNOTICE #chan"))
        )
        assertEquals(
            "Fan смотрит уже 5 трансляций подряд!",
            UserNoticeText.format(context, notice("@display-name=Fan;login=fan;msg-id=viewermilestone;msg-param-category=watch-streak;msg-param-value=5;system-msg=x :tmi.twitch.tv USERNOTICE #chan :yay"))
        )
        assertEquals(
            "Newbie впервые в чате! Поздоровайтесь!",
            UserNoticeText.format(context, notice("@display-name=Newbie;login=newbie;msg-id=ritual;msg-param-ritual-name=new_chatter;system-msg=x :tmi.twitch.tv USERNOTICE #chan :hello"))
        )
    }

    @Test
    fun `shared chat notices use their source type`() {
        val message = notice("@display-name=Viewer;login=viewer;msg-id=sharedchatnotice;source-msg-id=sub;msg-param-sub-plan=Prime;system-msg=x :tmi.twitch.tv USERNOTICE #chan")
        assertEquals("Viewer оформляет подписку с Prime!", UserNoticeText.format(context, message))
    }

    @Test
    fun `unknown types keep Twitch's text`() {
        assertNull(UserNoticeText.format(context, notice("@display-name=V;login=v;msg-id=brandnew;system-msg=Something\\shappened :tmi.twitch.tv USERNOTICE #chan")))
    }
}
