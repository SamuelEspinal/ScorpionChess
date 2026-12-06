"""Read-only account check before the manual live launcher; never converts an account."""
import argparse
import json
import os
import urllib.request
from ratings import USER_AGENT


def verify(username, allow_upgrade=False):
    token = os.environ.get('LICHESS_BOT_TOKEN')
    if not token:
        raise ValueError('LICHESS_BOT_TOKEN is missing')
    request = urllib.request.Request('https://lichess.org/api/account',
        headers={'User-Agent': USER_AGENT, 'Authorization': f'Bearer {token}'})
    with urllib.request.urlopen(request, timeout=20) as response:
        user = json.load(response)
    if user['username'].casefold() != username.casefold():
        raise ValueError('Token belongs to a different account; launcher stopped')
    if user.get('title') != 'BOT' and not allow_upgrade:
        raise ValueError('Dedicated account is not BOT yet; use -Upgrade once when ready for permanent conversion')
    return user['username'], user.get('title')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--username', required=True)
    parser.add_argument('--allow-upgrade', action='store_true', help='Allow a matching non-BOT account; does not convert it')
    args = parser.parse_args()
    try:
        username, title = verify(args.username, args.allow_upgrade)
    except Exception as error:
        parser.exit(1, f'Account preflight failed: {type(error).__name__}: {error}\n')
    print(f'Account verified: {username}; title={title or "not BOT yet"}. No account changes made.')


if __name__ == '__main__':
    main()
