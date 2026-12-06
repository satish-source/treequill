import { openDB, type IDBPDatabase } from 'idb';
import type { PlantCondition, PlantUse, ProtectionType } from './supabase';

export interface QueuedPlantingPayload {
  clientMutationId: string;
  speciesId: string | null;
  customSpeciesName: string | null;
  condition: PlantCondition;
  purpose: PlantUse;
  protectionType?: ProtectionType;
  treesCount: number;
  plantingDate: string;
  latitude: number;
  longitude: number;
  locationName: string | null;
  notes: string | null;
  isPublic: boolean;
  organizationId: string | null;
  replantedFromId?: string | null;
  queuedAt: string;
}

const DB_NAME = 'treequill-offline';
const STORE_NAME = 'pending_plantings';

async function getDb(): Promise<IDBPDatabase> {
  return openDB(DB_NAME, 1, {
    upgrade(db) {
      if (!db.objectStoreNames.contains(STORE_NAME)) {
        db.createObjectStore(STORE_NAME, { keyPath: 'clientMutationId' });
      }
    }
  });
}

export async function enqueueOfflinePlanting(item: QueuedPlantingPayload): Promise<void> {
  const db = await getDb();
  await db.put(STORE_NAME, item);
}

export async function listOfflinePlantings(): Promise<QueuedPlantingPayload[]> {
  const db = await getDb();
  return db.getAll(STORE_NAME);
}

export async function removeOfflinePlanting(clientMutationId: string): Promise<void> {
  const db = await getDb();
  await db.delete(STORE_NAME, clientMutationId);
}
