"""Locate an unexpired artifact uploaded by a successful trusted build job."""
import json
import os
import subprocess
import sys

def api(path, paginate=False):
    args = ["gh", "api", path]
    if paginate:
        args += ["--paginate", "--slurp"]
    return json.loads(subprocess.check_output(args))

def artifact_name(platform, key):
    return f"{platform}-verified-v2-{key}"

def find(platform, key, repo=None):
    repo = repo or os.environ["GITHUB_REPOSITORY"]
    name = artifact_name(platform, key)
    workflow = f".github/workflows/{platform}-release.yml"
    for page in api(f"repos/{repo}/actions/artifacts?name={name}&per_page=100", True):
        for artifact in page["artifacts"]:
            if artifact["expired"] or artifact["name"] != name:
                continue
            run_id = artifact["workflow_run"]["id"]
            run = api(f"repos/{repo}/actions/runs/{run_id}")
            if (run.get("path", "").split("@")[0] != workflow
                or (run.get("head_repository") or {}).get("full_name") != repo
                or run.get("event") not in ("pull_request", "workflow_dispatch")):
                continue
            # A build job may finish before unrelated jobs/the workflow finish.
            # Do not accept a skipped reuse job or an artifact from a failed job.
            jobs = api(f"repos/{repo}/actions/runs/{run_id}/jobs?filter=all&per_page=100", True)
            if any(job["name"] == "Build verified artifact" and job["conclusion"] == "success"
                   and job["started_at"] <= artifact["created_at"] <= job["completed_at"]
                   and any(step["name"] == "Upload verified artifact" and step["conclusion"] == "success"
                           for step in (job.get("steps") or []))
                   for jp in jobs for job in jp["jobs"]):
                return str(run_id)
    return ""

if __name__ == "__main__":
    print(find(*sys.argv[1:]))
