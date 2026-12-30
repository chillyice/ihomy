import test from "node:test";
import assert from "node:assert/strict";
import { inspect } from "./testflight-internal.mjs";

const baseline = "ios-old";
const preview = "ios-preview";
const address = "holder@example.invalid";

function fixture(options = {}) {
  const calls = [];
  let members = 0,
    builds = 0,
    groups = 0;
  let has = !!options.existing;
  const listing = (data, more = false) => ({
    data,
    links: more ? { next: "truncated" } : {},
  });
  const request = async (path, params, write) => {
    if (write !== undefined) {
      calls.push({ path, write });
      if (!options.ignored) has = true;
      return options.conflict ? 409 : 204;
    }
    if (path === "apps")
      return listing([{ id: "42", attributes: { bundleId: "top.ihomy.app" } }]);
    if (path === "builds") {
      const old = params["filter[version]"] === "22";
      if (!old) builds++;
      const row = {
        id: old ? baseline : options.changed && builds > 1 ? "other" : preview,
        attributes: {
          version: params["filter[version]"],
          processingState: old ? "VALID" : (options.processing ?? "VALID"),
          expired: !!options.expired,
        },
        relationships: { preReleaseVersion: { data: { id: "version" } } },
      };
      const data = options.duplicate && !old ? [row, row] : [row];
      return {
        ...listing(data, !!options.next),
        included: [
          {
            id: "version",
            attributes: {
              version: old ? "19.48" : (options.version ?? "20.1"),
              platform: options.platform ?? "IOS",
            },
          },
        ],
      };
    }
    if (path === "buildBetaDetails")
      return listing([
        {
          attributes: {
            internalBuildState: options.blocked
              ? "MISSING_EXPORT_COMPLIANCE"
              : has
                ? "IN_BETA_TESTING"
                : "READY_FOR_BETA_TESTING",
          },
        },
      ]);
    if (path === "apps/42/betaGroups") {
      groups++;
      const fields = params["fields[betaGroups]"].split(",");
      for (const key of ["publicLinkEnabled", "publicLink", "publicLinkId"])
        assert.ok(fields.includes(key));
      const group = {
        id: "manual",
        attributes: {
          isInternalGroup: !options.external,
          publicLinkEnabled:
            !!options.public || (!!options.latePublic && groups > 2),
          hasAccessToAllBuilds: !!options.automatic,
        },
      };
      if (options.noFlag) delete group.attributes.publicLinkEnabled;
      if (options.attributes)
        Object.assign(group.attributes, options.attributes);
      if (options.newLink && groups > 2)
        group.attributes.publicLink = "https://example.invalid/blocked";
      return listing(options.multiple ? [group, group] : [group]);
    }
    if (path === "betaGroups/manual/relationships/builds")
      return listing([
        ...(options.renamed ? [] : [{ id: baseline }]),
        ...(has ? [{ id: preview }] : []),
      ]);
    if (path === "users")
      return listing([
        { attributes: { roles: ["ACCOUNT_HOLDER"], username: address } },
      ]);
    if (path === "betaGroups/manual/betaTesters") {
      members++;
      const holder = {
        attributes: {
          email: options.other ? "other@example.invalid" : address,
        },
      };
      return listing(options.grew && members > 1 ? [holder, holder] : [holder]);
    }
    throw Error("Unexpected request");
  };
  const lines = [];
  return {
    calls,
    run: (values = {}) =>
      inspect({
        version: "20.1",
        number: "43",
        request,
        record: (...args) => lines.push(args),
        wait: async () => {},
        ...values,
      }),
    lines,
  };
}

test("inspection does not link a build or log identities", async () => {
  const { run, calls, lines } = fixture();
  assert.equal(await run(), false);
  assert.deepEqual(calls, []);
  assert.equal(JSON.stringify(lines).includes(address), false);
});
test("links the matching build once and checks actual access", async () => {
  const { run, calls } = fixture();
  assert.equal(await run({ assign: true }), true);
  assert.equal(await run({ assign: true }), true);
  assert.deepEqual(calls, [
    { path: "betaGroups/manual/relationships/builds", write: preview },
  ]);
});
test("overlapping assignment is accepted only when confirmed by Apple", async () => {
  const { run, calls } = fixture({ conflict: true });
  assert.equal(await run({ assign: true }), true);
  assert.equal(calls.length, 1);
  const missing = fixture({ conflict: true, ignored: true });
  await assert.rejects(missing.run({ assign: true }), /Access not confirmed/);
  assert.equal(missing.calls.length, 1);
});
for (const options of [
  {
    attributes: {
      publicLinkEnabled: null,
      publicLink: null,
      publicLinkId: null,
    },
  },
  { noFlag: true },
]) {
  test(
    "accepts empty link fields only on the verified original group " +
      JSON.stringify(options),
    async () => {
      const { run, calls, lines } = fixture(options);
      assert.equal(await run(), false);
      assert.deepEqual(calls, []);
      assert.equal(await run({ assign: true }), true);
      assert.deepEqual(calls, [
        { path: "betaGroups/manual/relationships/builds", write: preview },
      ]);
      assert.ok(
        lines.some((line) => line[0] === "GROUP_CHECK" && line[6] === 1),
      );
      assert.equal(JSON.stringify(lines).includes(address), false);
    },
  );
}
for (const options of [
  { noFlag: true, external: true },
  { noFlag: true, automatic: true },
  { noFlag: true, other: true },
  { noFlag: true, multiple: true },
  { noFlag: true, renamed: true },
  { noFlag: true, newLink: true },
  { attributes: { publicLinkEnabled: null, publicLinkId: "unexpected" } },
  { attributes: { publicLink: "https://example.invalid/blocked" } },
  { attributes: { publicLinkEnabled: 0 } },
  { attributes: { publicLinkEnabled: "false" } },
  { attributes: { hasAccessToAllBuilds: null } },
  { attributes: { isInternalGroup: null } },
  { public: true },
  { external: true },
  { latePublic: true },
  { automatic: true },
  { multiple: true },
  { renamed: true },
  { grew: true },
  { other: true },
  { version: "20.2" },
  { platform: "TV_OS" },
  { changed: true },
  { processing: "INVALID" },
  { processing: "PROCESSING" },
  { expired: true },
  { blocked: true },
  { next: true },
  { duplicate: true },
]) {
  test("refuses writes on " + JSON.stringify(options), async () => {
    const { run, calls } = fixture(options);
    await assert.rejects(run({ assign: true }));
    assert.equal(calls.length, 0);
  });
}
