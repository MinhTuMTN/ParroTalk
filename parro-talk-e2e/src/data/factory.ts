import { letters, uid } from '../utils/random';

const PREFIX = 'e2e';

/** Test-data factories. Generated data is prefixed so it can be identified/cleaned up. */
export const factory = {
  email: () => `${PREFIX}+${Date.now()}${uid(4)}@example.com`,
  /** Backend requires >= 6 chars. */
  password: () => `Pw!${uid(8)}9`,
  /** Generic name for entities (lessons, tags, ...). */
  name: (label = 'item') => `${PREFIX}-${label}-${uid()}`,
  /** Backend RegisterRequest.fullName: letters & spaces only, max 50. */
  fullName: () => `Etoe Tester ${letters(6)}`,
  user: () => ({ email: factory.email(), password: factory.password(), fullName: factory.fullName() }),
};
