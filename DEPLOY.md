# Putting Ramaiah Lab on AWS

> **Status:** these scripts pass a syntax check, and the Docker sandbox they use passed its tests on a Mac.
> They have **not yet been run against a real AWS account**, so expect to check the first deployment carefully.

## What gets created
One Ubuntu server (default `t3.medium`, region `ap-south-1`, Mumbai), 20 GB of encrypted disk,
one fixed public IP address and a firewall. Students reach port 8443 over HTTPS.
SSH is open only to the address you deploy from. The server has no AWS permissions of its own.

**AWS charges for these while they exist.** Check current prices at https://aws.amazon.com/ec2/pricing/ and
set a budget alert in the AWS Billing console before you start. `stop` does not end all charges
(disk and IP address are still billed). `down` deletes everything.

## Steps (you run these yourself)
1. Create or use your own AWS account, and set up the command line with `aws configure`.
   Do not share your access keys with anyone, including in a chat.
2. From this folder:
   ```bash
   ./deploy/aws/deploy.sh up
   ```
   It shows the account and region and asks you to type `yes`.
3. Read the teacher's first password with the `ssh` command it prints. You must change it at first sign-in.
4. Hand students the `student-package` folder. They need Java 17 or newer. They open `Ramaiah Lab.bat`
   (Windows) or `Ramaiah Lab.command` (Mac). If macOS blocks it, run `java -jar codelab.jar` inside the folder.

| Command | What it does |
|---|---|
| `deploy.sh update` | Upload a new version |
| `deploy.sh stop` / `start` | Pause or resume the server |
| `deploy.sh backup` | Download the class data (contains student details: keep it private) |
| `deploy.sh down` | Delete the server **and all class data** |

Before an important lab or exam, run a rehearsal with several people at once.

## Sending login emails
Email is **off** until you set it up on the server.

1. Choose a mail service. With **Amazon SES**, verify your sender address and create *SMTP credentials*.
   New SES accounts are in a sandbox that only sends to verified addresses, so request production access early.
   (Gmail also works with an app password, but has daily sending limits.)
2. Sign in to the server and edit the settings file:
   ```bash
   ssh -i ~/.ssh/codelab-key.pem ubuntu@YOUR_SERVER_IP
   ```
   ```bash
   sudo nano /etc/codelab/mail.env
   ```
   ```bash
   sudo systemctl restart codelab
   ```
3. In the app, open **Classrooms**. The line under the title shows whether email is ready.
4. Test with one student that uses your own email address before importing a whole class.

## Things to know
- The certificate is made for the server's IP address and lasts one year. To renew it, delete
  `/etc/codelab/server.p12`, run `deploy.sh update`, and hand out the new student package.
- Restarting the server signs everyone out. Saved data and drafts are kept.
- The service user is in the `docker` group, which is powerful. Use this server only for Ramaiah Lab.
