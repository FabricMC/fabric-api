/*
 * Copyright (c) 2016, 2017, 2018, 2019 FabricMC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package net.fabricmc.fabric.test.transfer.unittests;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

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
