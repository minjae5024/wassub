export type JiraDependencyKind = "required" | "blocking" | "reference";

export type JiraDependency = {
  issueId: string;
  prerequisiteId: string;
  kind: JiraDependencyKind;
  note: string;
  registeredBy: string;
};

export type JiraDependencyStore = {
  dependencies: JiraDependency[];
  confirmedNoDependency: string[];
};

export interface JiraDependencyRepository {
  load(): JiraDependencyStore | null;
  save(store: JiraDependencyStore): void;
  clear(): void;
}

const STORAGE_KEY = "wassub:jira-dependencies";

function isDependency(value: unknown): value is JiraDependency {
  if (!value || typeof value !== "object") return false;
  const dependency = value as Partial<JiraDependency>;
  return (
    typeof dependency.issueId === "string" &&
    typeof dependency.prerequisiteId === "string" &&
    (dependency.kind === "required" ||
      dependency.kind === "blocking" ||
      dependency.kind === "reference") &&
    typeof dependency.note === "string" &&
    typeof dependency.registeredBy === "string"
  );
}

class LocalStorageJiraDependencyRepository
  implements JiraDependencyRepository
{
  load() {
    const saved = window.localStorage.getItem(STORAGE_KEY);
    if (!saved) return null;

    try {
      const parsed: unknown = JSON.parse(saved);
      if (Array.isArray(parsed) && parsed.every(isDependency)) {
        return { dependencies: parsed, confirmedNoDependency: [] };
      }
      if (!parsed || typeof parsed !== "object") return null;

      const store = parsed as Partial<JiraDependencyStore>;
      if (
        !Array.isArray(store.dependencies) ||
        !store.dependencies.every(isDependency) ||
        !Array.isArray(store.confirmedNoDependency) ||
        !store.confirmedNoDependency.every(
          (issueId) => typeof issueId === "string",
        )
      ) {
        return null;
      }
      return store as JiraDependencyStore;
    } catch {
      return null;
    }
  }

  save(store: JiraDependencyStore) {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(store));
  }

  clear() {
    window.localStorage.removeItem(STORAGE_KEY);
  }
}

export const jiraDependencyRepository: JiraDependencyRepository =
  new LocalStorageJiraDependencyRepository();
