import { defineRailway, github, postgres, project, service, volume } from "railway/iac";

export default defineRailway(() => {
  const KheloYaar = github("ishankatiyar/Khelo-Yaar");

  const Postgres = postgres("Postgres", { region: "iad" });
  Postgres.deploy = { multiRegionConfig: { iad: { numReplicas: 1 } } };
  Postgres.networking = { privateNetworkEndpoint: "postgres" };
  const postgresVolume = volume("postgres-volume", { alerts: { usage: { "100": {}, "80": {}, "95": {} } }, allowOnlineResize: true, region: "iad", sizeMB: 500 });
  const backend = service("backend", {
    source: KheloYaar,
    rootDirectory: "backend",
    build: { buildEnvironment: "V3", builder: "DOCKERFILE", dockerfilePath: "Dockerfile" },
    replicas: { "iad": 1 },
  });
  const frontend = service("frontend", {
    source: KheloYaar,
    build: { buildEnvironment: "V3", builder: "DOCKERFILE", dockerfilePath: "Dockerfile" },
    replicas: { "iad": 1 },
  });

  return project("khelo-yaar", {
    variables: { managed: false },
    resources: [backend, Postgres, frontend, postgresVolume],
  });
});
