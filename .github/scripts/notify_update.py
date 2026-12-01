"""Send a data-only FCM message to the "updates" topic so installed copies fetch the new release."""
import json
import os
import sys

import google.auth.transport.requests
import requests
from google.oauth2 import service_account

build = sys.argv[1]
info = json.loads(os.environ["FIREBASE_SERVICE_ACCOUNT"])
creds = service_account.Credentials.from_service_account_info(
    info, scopes=["https://www.googleapis.com/auth/firebase.messaging"]
)
creds.refresh(google.auth.transport.requests.Request())

resp = requests.post(
    f"https://fcm.googleapis.com/v1/projects/{info['project_id']}/messages:send",
    headers={"Authorization": f"Bearer {creds.token}"},
    json={
        "message": {
            "topic": "updates",
            "data": {"type": "update", "build": str(build)},
            "android": {"priority": "high"},
        }
    },
    timeout=30,
)
print(resp.status_code, resp.text)
resp.raise_for_status()
