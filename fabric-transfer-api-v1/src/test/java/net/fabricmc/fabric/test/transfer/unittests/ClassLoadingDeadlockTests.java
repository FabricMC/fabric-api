package net.fabricmc.fabric.test.transfer.unittests;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class ClassLoadingDeadlockTests extends AbstractTransferApiTest {
	@BeforeAll
	static void beforeAll() {
		bootstrap();
	}

	@Test
	@Timeout(value = 3, unit = TimeUnit.SECONDS)
	void loadingCauldronFluidContentAndFluidStorageOffThreadShouldNotDeadlock() throws Exception {
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);

		Thread thread1 = new Thread(() -> {
			try {
				ready.countDown();
				start.await();
				Class.forName("net.fabricmc.fabric.api.transfer.v1.fluid.CauldronFluidContent");
			} catch (InterruptedException | ClassNotFoundException e) {
				throw new RuntimeException(e);
			}
		});

		Thread thread2 = new Thread(() -> {
			try {
				ready.countDown();
				start.await();
				Class.forName("net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage");
			} catch (InterruptedException | ClassNotFoundException e) {
				throw new RuntimeException(e);
			}
		});

		thread1.start();
		thread2.start();

		ready.await();
		start.countDown();

		thread1.join();
		thread2.join();
	}
}
