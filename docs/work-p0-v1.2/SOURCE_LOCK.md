# Source lock

## Remotes

| Ref | SHA at lock | Evidence |
|---|---|---|
| PR #346 source branch `fix/26kf-path-boundary-and-fish-gate-v1` | `657385883204784021528fd62c8b863441d7b9c4` | `git ls-remote origin` |
| Source parent | `c6689a7cbee802d94ce30656e8e20ed8a1c7a4eb` | `git show -s` |
| PR base `fix/det-fish-v03-main-runtime-closure` | `6ec43662ef76c6ffee8530148098649496ab7fb1` | `git ls-remote origin` |
| Main | `21295d95c3213acbe0da1de8557dfdab6ad20ce7` | `git ls-remote origin` |

At the final check, the PR source branch points to `2b80b683d290551d980de05e6081de9f38226ad3`; it was advanced from `657385883204784021528fd62c8b863441d7b9c4` by a normal fast-forward push. Base and Main were not modified. GitHub PR metadata and Actions run details could not be read because the API tunnel returned 403, so Open/Draft state and remote CI result are unverified.

## Worktrees

- Isolated development worktree: `/tmp/Yujian_App_P0_V1_2`, created clean at `657385883204784021528fd62c8b863441d7b9c4`.
- Original feature checkout: `/workspace/Yujian_App_PR346`, HEAD `63dd7c0ebb0b1a6f1dd3ff1492272b898a8a4e64`, 93 tracked/untracked status entries. It was not cleaned, reset, stashed or edited.
- Main checkout: `/workspace/Yujian_App`, HEAD `03db3692669847084d7e48fc3128f85cbf832af9`, untouched.
- Final local code HEAD: `2b80b683d290551d980de05e6081de9f38226ad3`, with parent chain through `d992040190d15f9ef340f7756ac1543208b1f851` to remote `6573858…`.
- Fish-Mask reference: `18694061757-ctrl/Fish-Mask-Gold-Contour-Lab-Demo`, branch `main`, SHA `d838a8a716c221ca01a76fcd7d44d101c7d4b893`, parent `289d1c792452e5b67eefb81b87d49ede5d2698c5`.

## Environment

- Gradle wrapper in both projects: 9.3.1.
- AGP in both projects: 9.1.1.
- Yujian Kotlin: 2.2.10; Fish-Mask Kotlin: 2.4.21.
- Local Yujian build used JDK 21 with the project’s JDK 17 toolchain available; Android SDK platforms 35/36.
- Temporary `local.properties` SDK-path substitution was restored byte-for-byte (SHA256 `00442ca5571017eaa602a8267c4b0c95b33f99e4ca945742a188352aeeaa2fe5`).
- No `/dev/kvm`, Emulator executable or attached ADB device.
- Build and test logs are retained in the evidence package. No token or credential value is included.

## GitHub delivery

`git push origin HEAD:refs/heads/fix/26kf-path-boundary-and-fish-gate-v1` succeeded without force. A subsequent `git ls-remote` returned the exact pushed SHA. GitHub Actions status and PR metadata remain unreadable through the current API tunnel; no Exact-HEAD CI PASS is claimed.
