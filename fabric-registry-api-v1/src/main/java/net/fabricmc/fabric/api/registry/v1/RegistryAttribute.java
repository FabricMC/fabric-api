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

package net.fabricmc.fabric.api.registry.v1;

public enum RegistryAttribute {
	/**
	 * Registry will be synced to the client when modded. Requires Fabric Registry Sync.
	 */
	SYNCED,

	/**
	 * Registry has been modded.
	 */
	MODDED,

	/**
	 * Registry is optional, any connecting client will not be disconnected if the registry is not present.
	 */
	OPTIONAL,

	/**
	 * Registry contents are validated to contain all entries available previously. Requires Fabric Registry Sync.
	 */
	SAVE_DATA_VALIDATED
}
