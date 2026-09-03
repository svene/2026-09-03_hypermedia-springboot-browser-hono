package org.svenehrke.demo.inbound.web.infra;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Dev-only: polls the emitted browser bundle and tells the browser to reload when
 * it changes. There is no server-side JS engine anymore — the hono templates run
 * in the browser — so this only has to broadcast; nothing to re-initialise.
 */
@Component
@Profile("dev") // only active in dev
public class JsBundleWatcher {

	private static final Logger log = LoggerFactory.getLogger(JsBundleWatcher.class);

	/** esbuild output, relative to the working dir (see package.json `build`). */
	private static final Path BUNDLE = Path.of("src/main/resources/static/js/hono/hx-hono.js");

	private final DevReloadSSE devReloadSSE;

	private long lastModified = -1;

	public JsBundleWatcher(DevReloadSSE devReloadSSE) {
		this.devReloadSSE = devReloadSSE;
	}

	@Scheduled(fixedDelay = 500)
	public void checkFile() {
		if (!Files.exists(BUNDLE)) {
			return;
		}

		long current = BUNDLE.toFile().lastModified();

		if (current != lastModified) {
			lastModified = current;
			log.info("hx-hono.js changed → reloading browser");
			devReloadSSE.broadcastReload();
		}
	}
}
