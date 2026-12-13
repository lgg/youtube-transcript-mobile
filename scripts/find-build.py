import json
import os
import subprocess
import sys

def api(path):
    return json.loads(subprocess.check_output(["gh","api",path,"--paginate","--slurp"]))

def find(platform,key):
    repo=os.environ["GITHUB_REPOSITORY"]
    name=f"{platform}-{'ipa' if platform=='ios' else 'apk'}-{key}"
    workflow=f".github/workflows/{platform}-release.yml"
    for page in api(f"repos/{repo}/actions/artifacts?name={name}&per_page=100"):
        for artifact in page["artifacts"]:
            if artifact["expired"] or artifact["name"]!=name:
                continue
            run_id=artifact["workflow_run"]["id"]
            run=json.loads(subprocess.check_output(["gh","api",f"repos/{repo}/actions/runs/{run_id}"]))
            if (run["conclusion"]=="success" and run["path"]==workflow
                and run["head_repository"]["full_name"]==repo
                and run["event"] in ("pull_request","workflow_dispatch")):
                return str(run_id)
    return ""

if __name__=="__main__":
    print(find(*sys.argv[1:]))
