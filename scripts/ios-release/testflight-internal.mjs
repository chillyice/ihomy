// Check a single iOS build and its existing internal group. No tester or group creation.
import { createPrivateKey, sign } from "node:crypto";
import { readFileSync } from "node:fs";
import { pathToFileURL } from "node:url";
import { setTimeout as sleep } from "node:timers/promises";

const bundle = "top.ihomy.app";
const identifier = (value) => {
  if (typeof value !== "string" || !/^[a-zA-Z0-9-]+$/.test(value))
    throw Error("Invalid reference");
  return value;
};
const state = (value) => (/^[A-Z_]{1,65}$/.test(value) ? value : "UNKNOWN");
const unique = (rows, message) => {
  if (rows.length !== 1) throw Error(message);
  return rows[0];
};
const complete = (result) => {
  if (result?.links?.next || !Array.isArray(result?.data))
    throw Error("Incomplete response");
  return result.data;
};
const active = (row) =>
  row?.attributes?.processingState === "VALID" &&
  row.attributes.expired === false;
const manualInternal = (group) =>
  group?.attributes?.isInternalGroup === true &&
  group.attributes.hasAccessToAllBuilds === false;
const permissible = (group) => {
  if (!manualInternal(group)) return false;
  // ASC may leave the public-link fields empty for an internal group.
  // Never rely on a falsy flag alone or log a URL, a group ID or a tester.
  const { publicLinkEnabled, publicLink, publicLinkId } = group.attributes;
  return (
    (publicLinkEnabled === false || publicLinkEnabled == null) &&
    publicLink == null &&
    publicLinkId == null
  );
};
const ready = (phase) =>
  ["READY_FOR_BETA_TESTING", "IN_BETA_TESTING"].includes(phase);

function client({ ASC_KEY_P8, ASC_ISSUER_ID, ASC_KEY_ID }) {
  const key = createPrivateKey(Buffer.from(ASC_KEY_P8.trim(), "base64"));
  const encode = (obj) =>
    Buffer.from(JSON.stringify(obj)).toString("base64url");
  const header = encode({
    alg: "ES256",
    kid: identifier(ASC_KEY_ID),
    typ: "JWT",
  });
  return async (path, params = {}, build) => {
    const iat = Math.floor(Date.now() / 1000);
    const claims = {
      iss: identifier(ASC_ISSUER_ID),
      iat,
      exp: iat + 300,
      aud: "appstoreconnect-v1",
    };
    const input = header + "." + encode(claims);
    const digest = sign("sha256", Buffer.from(input), {
      key,
      dsaEncoding: "ieee-p1363",
    });
    const bearer = input + "." + digest.toString("base64url");
    const url = new URL("https://api.appstoreconnect.apple.com/v1/" + path);
    url.search = new URLSearchParams(params);
    const init = {
      headers: {
        Authorization: "Bearer " + bearer,
        Accept: "application/json",
      },
      redirect: "error",
      signal: AbortSignal.timeout(20000),
    };
    if (build !== undefined) {
      if (!/^betaGroups\/[a-zA-Z0-9-]+\/relationships\/builds$/.test(path))
        throw Error("Invalid destination");
      init.method = "POST";
      init.headers["Content-Type"] = "application/json";
      init.body = JSON.stringify({
        data: [{ type: "builds", id: identifier(build) }],
      });
    }
    const response = await fetch(url, init);
    if (build !== undefined && (response.ok || response.status === 409))
      return response.status;
    if (!response.ok) throw Error("HTTP " + response.status);
    return response.json();
  };
}

export async function inspect({
  version,
  number,
  assign = false,
  request,
  wait = sleep,
  record = console.log,
}) {
  if (!/^\d+\.\d+$/.test(version) || !/^[1-9]\d{0,8}$/.test(number))
    throw Error("Invalid build");
  const response = await request("apps", {
    "filter[bundleId]": bundle,
    "fields[apps]": "bundleId",
    limit: 2,
  });
  const app = unique(
    complete(response).filter((x) => x.attributes?.bundleId === bundle),
    "App mismatch",
  );
  const appId = identifier(app.id);
  const find = async (version, number) => {
    const result = await request("builds", {
      "filter[app]": appId,
      "filter[version]": number,
      include: "preReleaseVersion",
      limit: 100,
    });
    const rows = complete(result).filter(
      (r) =>
        r.attributes?.version === number &&
        result.included?.some(
          (v) =>
            v.id === r.relationships?.preReleaseVersion?.data?.id &&
            v.attributes?.version === version &&
            v.attributes.platform === "IOS",
        ),
    );
    if (rows.length > 1) throw Error("Ambiguous build");
    return rows[0];
  };
  const internal = async (row) => {
    const results = await request("buildBetaDetails", {
      "filter[build]": identifier(row.id),
      "fields[buildBetaDetails]": "internalBuildState",
      limit: 2,
    });
    const details = complete(results);
    if (!details.length) return "UNKNOWN";
    return state(
      unique(details, "Ambiguous details").attributes?.internalBuildState,
    );
  };
  let target;
  let phase;
  for (let attempt = 0; attempt < (assign ? 31 : 1); attempt++) {
    if (attempt) await wait(30000);
    target = await find(version, number);
    const processing = target
      ? state(target.attributes.processingState)
      : "NOT_FOUND";
    phase = active(target) ? await internal(target) : "UNKNOWN";
    record("BUILD", version, number, processing, phase);
    if (
      ["INVALID", "FAILED"].includes(processing) ||
      target?.attributes?.expired ||
      ["MISSING_EXPORT_COMPLIANCE", "EXPIRED"].includes(phase)
    )
      throw Error("Build rejected or waiting for compliance");
    if (active(target) && ready(phase)) break;
  }
  if (!active(target) || !ready(phase)) throw Error("Build unavailable");
  const targetId = identifier(target.id);
  // V19.48 (22) was delivered to this account-holder-only group. Never infer a group from its name.
  const baseline = await find("19.48", "22");
  if (!baseline || baseline.id === targetId) throw Error("No reference build");
  const previous = identifier(baseline.id);
  const groups = async () =>
    complete(
      await request("apps/" + appId + "/betaGroups", {
        "fields[betaGroups]":
          "isInternalGroup,hasAccessToAllBuilds,publicLinkEnabled,publicLink,publicLinkId",
        limit: 200,
      }),
    );
  const association = (gid) =>
    "betaGroups/" + identifier(gid) + "/relationships/builds";
  const linked = async (gid) =>
    complete(await request(association(gid), { limit: 200 })).map((r) =>
      identifier(r.id),
    );
  const candidates = [];
  const manual = (await groups()).filter(manualInternal);
  const eligible = manual.filter(permissible);
  for (const group of eligible) {
    if ((await linked(group.id)).includes(previous)) candidates.push(group);
  }
  record(
    "GROUP_CHECK",
    "MANUAL_INTERNAL",
    manual.length,
    "NO_PUBLIC_LINK",
    eligible.length,
    "UNSET_LINK_FLAG",
    eligible.filter((g) => g.attributes.publicLinkEnabled == null).length,
    "REFERENCE_MATCHES",
    candidates.length,
  );
  const group = identifier(
    unique(candidates, "Original group missing or ambiguous").id,
  );
  const holder = async () => {
    const fields = { "fields[users]": "username,roles" };
    let listing;
    try {
      listing = await request("users", {
        ...fields,
        "filter[roles]": "ACCOUNT_HOLDER",
        limit: 2,
      });
    } catch (e) {
      if (e.message !== "HTTP 400") throw e;
    }
    if (!listing?.data?.length)
      listing = await request("users", { ...fields, limit: 200 });
    const owners = complete(listing).filter((r) =>
      r.attributes?.roles?.includes("ACCOUNT_HOLDER"),
    );
    const email = unique(owners, "No unique account holder")
      .attributes.username?.trim()
      .toLowerCase();
    if (!email?.includes("@")) throw Error("Account holder unknown");
    return email;
  };
  const verify = async () => {
    if (!(await groups()).some((row) => row.id === group && permissible(row)))
      throw Error("Group scope changed");
    const refs = await linked(group);
    if (!refs.includes(previous)) throw Error("Baseline changed");
    const owner = await holder();
    const members = complete(
      await request("betaGroups/" + group + "/betaTesters", { limit: 100 }),
    );
    const tester = unique(members, "Group must contain a single tester");
    if (tester.attributes?.email?.trim().toLowerCase() !== owner)
      throw Error("Group membership changed");
    return refs.includes(targetId);
  };
  const before = await verify();
  record("ACCOUNT_HOLDER_ONLY", "YES", "ACCESS_BEFORE", before ? "YES" : "NO");
  if (!assign) return before;
  if (!before) {
    const fresh = await find(version, number);
    if (
      !active(fresh) ||
      fresh.id !== targetId ||
      !ready(await internal(fresh))
    )
      throw Error("Build changed");
    if (!(await verify())) {
      const code = await request(association(group), {}, targetId);
      record("LINK_ONE_BUILD", code);
    }
  }
  for (const delay of [0, 3000, 7000, 15000, 30000, 60000]) {
    if (delay) await wait(delay);
    if (!(await verify())) continue;
    const fresh = await find(version, number);
    if (!active(fresh) || fresh.id !== targetId) throw Error("Build changed");
    phase = await internal(fresh);
    record("ACCESS_AFTER", "YES", version, number, phase);
    if (phase === "IN_BETA_TESTING") return true;
  }
  throw Error("Access not confirmed");
}

if (
  process.argv[1] &&
  import.meta.url === pathToFileURL(process.argv[1]).href
) {
  try {
    const version = readFileSync(
      new URL("../../VERSION", import.meta.url),
      "utf8",
    ).trim();
    if (
      !/^V\d+\.\d+$/.test(version) ||
      version.slice(1) !== process.env.RELEASE_VERSION
    )
      throw Error("Version mismatch");
    await inspect({
      version: version.slice(1),
      number: process.env.BUILD_NUMBER,
      assign: process.env.CONFIRM_INTERNAL === "true",
      request: client(process.env),
    });
  } catch (e) {
    console.error(
      "TestFlight verification failed",
      /^(?:HTTP \d{3}|[a-zA-Z ]{6,64})$/.test(e.message)
        ? e.message
        : "Unexpected response",
    );
    process.exitCode = 1;
  }
}
