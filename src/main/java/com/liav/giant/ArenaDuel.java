package com.liav.giant;

import java.util.concurrent.ThreadLocalRandom;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * The battle arena in her house: rock - paper - scissors with real buttons.
 * Big "3... 2... 1..." on the screen, then you have 5 seconds to press a button
 * (cobblestone = rock, white wool = paper, iron = scissors) or write it in chat. First to 2 wins.
 * Beat her and you're free!
 */
final class ArenaDuel {
	enum Outcome { RUNNING, PLAYER_WON, GIANT_WON }

	private enum Phase { INTRO, COUNT, CHOOSE, RESULT }

	static final int TO_WIN = 2, CHOOSE_TICKS = 5 * 20;
	private static final String[] NAMES = {"אבן ✊", "נייר ✋", "מספריים ✌️"};

	private Phase phase = Phase.INTRO;
	private long phaseAt = -1;
	private int you, me, chatChoice = -1;

	/** You can also write your choice in chat. */
	void chatChoice(String t) {
		if (phase != Phase.CHOOSE) return;
		chatChoice = Conversation.has(t, "אבן", "rock") ? 0 : Conversation.has(t, "נייר", "paper") ? 1
				: Conversation.has(t, "מספריים", "scissors") ? 2 : -1;
	}

	boolean choosing() { return phase == Phase.CHOOSE; }

	Outcome tick(ServerLevel level, GiantEntity g, ServerPlayer p, Hideout h) {
		long now = level.getGameTime();
		if (phaseAt < 0) {
			phaseAt = now;
			Vec3 spot = h.arenaPlayerSpot();
			p.teleportTo(spot.x, spot.y, spot.z);
			title(p, "⚔️ זירת קרב! ⚔️", "אבן, נייר או מספריים - מי שמנצח 2 פעמים זוכה", ChatFormatting.GOLD);
			g.say("⚔️ ברוך הבא לזירה! הכפתורים מולך: אבן = אבן-חצץ, נייר = צמר לבן, מספריים = ברזל. אם תנצח אותי 2 פעמים - אתה חופשי! 😤");
		}
		// stay in the arena
		if (!h.arena().contains(p.position())) {
			Vec3 spot = h.arenaPlayerSpot();
			p.teleportTo(spot.x, spot.y, spot.z);
		}
		long t = now - phaseAt;
		switch (phase) {
			case INTRO -> {
				if (t >= 70) next(Phase.COUNT, now);
			}
			case COUNT -> {
				if (t == 0) { h.pressedButton(level); title(p, "3", score(), ChatFormatting.RED); beep(level, p, 0.8f); }
				if (t == 20) { title(p, "2", score(), ChatFormatting.YELLOW); beep(level, p, 1.0f); }
				if (t == 40) { title(p, "1", score(), ChatFormatting.GREEN); beep(level, p, 1.2f); }
				if (t == 60) {
					title(p, "אבן... נייר... מספריים!", "לחץ על כפתור! ⏱️", ChatFormatting.LIGHT_PURPLE);
					beep(level, p, 1.6f);
					h.pressedButton(level); // ignore early presses
					chatChoice = -1;
					next(Phase.CHOOSE, now);
				}
			}
			case CHOOSE -> {
				int pick = h.pressedButton(level);
				if (pick < 0) pick = chatChoice;
				p.sendOverlayMessage(Component.literal("⏱️ לחץ על כפתור! " + Math.max(0, (CHOOSE_TICKS - t) / 20 + 1)));
				if (pick >= 0 || t >= CHOOSE_TICKS) {
					int her = ThreadLocalRandom.current().nextInt(3);
					String line;
					if (pick < 0) {
						me++;
						line = "לא בחרת בזמן! 😜 הנקודה שלי";
					} else if (pick == her) {
						line = "תיקו! 😮 עוד פעם";
					} else if ((pick - her + 3) % 3 == 1) {
						you++;
						line = "ניצחת בסיבוב! 🎉";
					} else {
						me++;
						line = "ניצחתי בסיבוב! 😎";
					}
					String vs = (pick < 0 ? "❓" : NAMES[pick]) + "  נגד  " + NAMES[her];
					title(p, vs, line + "   " + score(), ChatFormatting.AQUA);
					g.swingNow();
					g.say(vs + " - " + line);
					next(Phase.RESULT, now);
				}
			}
			case RESULT -> {
				if (t >= 60) {
					if (you >= TO_WIN) {
						title(p, "🏆 ניצחת! 🏆", "אתה חופשי!", ChatFormatting.GOLD);
						return Outcome.PLAYER_WON;
					}
					if (me >= TO_WIN) {
						title(p, "😎 הענקית ניצחה", "חזרה לכלוב...", ChatFormatting.RED);
						return Outcome.GIANT_WON;
					}
					next(Phase.COUNT, now);
				}
			}
		}
		return Outcome.RUNNING;
	}

	private String score() { return "אתה " + you + " : " + me + " ענקית"; }

	private void next(Phase ph, long now) {
		phase = ph;
		phaseAt = now;
	}

	private static void title(ServerPlayer p, String big, String small, ChatFormatting color) {
		p.connection.send(new ClientboundSetTitlesAnimationPacket(3, 30, 6));
		p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(small)));
		p.connection.send(new ClientboundSetTitleTextPacket(Component.literal(big).withStyle(color, ChatFormatting.BOLD)));
	}

	private static void beep(ServerLevel level, ServerPlayer p, float pitch) {
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.PLAYERS, 1f, pitch);
	}
}
