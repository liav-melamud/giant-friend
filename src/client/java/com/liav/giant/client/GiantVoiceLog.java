package com.liav.giant.client;

final class GiantVoiceLog {
	private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("giantfriend");
	static void info(String s) { LOG.info(s); }
}
