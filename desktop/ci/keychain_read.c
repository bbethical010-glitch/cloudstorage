// What a computer account gets when it asks for the key in a copy of the owner's Keychain, without a question on the screen.
#include <Security/Security.h>
#include <stdio.h>
int main(int n, char **a) {
    SecKeychainRef k; SecKeychainStatus open = 0; UInt32 size = 0; void *data = NULL; SecKeychainItemRef item = NULL;
    SecKeychainSetUserInteractionAllowed(false);
    if (n != 4 || SecKeychainOpen(a[1], &k)) return 2;
    OSStatus status = SecKeychainGetStatus(k, &open);
    OSStatus found = SecKeychainFindGenericPassword(k, strlen(a[2]), a[2], strlen(a[3]), a[3], NULL, NULL, &item);
    OSStatus read = SecKeychainFindGenericPassword(k, strlen(a[2]), a[2], strlen(a[3]), a[3], &size, &data, NULL);
    printf("status=%d unlocked=%d found=%d read=%d bytes=%u\n", (int)status, (int)(open & kSecUnlockStateStatus), (int)found, (int)read, size);
    return 0;
}
