# Test protocol 0.62.0

28 December 2026.

Only WikAiWalk-test. It installs over 0.61.0 and keeps its data. The app is smaller, has a quicker camera button and some more fixes. What was made smaller can only be seen on a real phone, so please try these:

1. **Start.** Are your profiles, keys, **Your places** and photos still there?
2. **Translate.** Open a place in another language than your profile's, and switch between the translation and **Original**.
3. **Tap a name.** Tap a restaurant or shop on the map that has no pin. Its card should open.
4. **Listen**, with Google's voice and with the voice of your phone. Switch off the screen for a minute. Does the story go on?
5. **Backup.** See the steps below.
6. **Camera button.** Tap it: the camera opens at once. Hold it: the photos of your phone open at once. Try both on the map and while a place is open.
7. **Paste.** Open a key in the **Global settings**, for example under **Stories**, and tap **Replace key**. There is a **Paste** button in the field. You can cancel afterwards.
8. **Stop an answer.** Ask a question, open the **Global settings** while the answer is spoken, and go back. **Stop the answer** is still there.
9. **Two stories.** Tap **Listen** at one place and at another one right after it, a few times. The second story always plays.

## Backup and restore, with photos

Do these in order, and only in WikAiWalk-test. Step 6 deletes that app with its data. Your normal WikAiWalk is not touched.

1. **Prepare.** Have at least one own profile, one key, two stars, two heard places and three photos: two on places and one of an object. If you have a key for OpenWeather, one photo should show its weather. Write down how many you have of each, and take a screenshot of **Usage and costs**.
2. **Back up now.** Open **Global settings**, **Backup**. Choose a folder and a password, and switch on **Include photos**. Tap **Back up now** and wait until the count of the photos is through. In your files, the folder has a new `.wikaiw` file and the folder **WikAiWalk photos**.
3. **Only add what's missing.** Remove one star, one heard place and one photo, that one **Only from WikAiWalk**. Tap **Import a backup**, choose the file, and then **Only add what's missing**. All three come back, and nothing is there twice.
4. **Replace everything.** Add a new star and change a setting. Import again with **Replace everything**. The new star is gone, and the setting is as in the backup.
5. **Wrong password.** Import once more and type a wrong password. The app says so, and nothing changes.
6. **Like a new phone.** First check that the backup from step 2 is still in the folder. Then delete WikAiWalk-test and install it again. On its first screen, tap **Import** and choose the file. When the app asks for your photos, tap **Choose a folder** and choose the one with your backups. Compare with your notes: profiles, keys, stars, heard places, budgets, and the photos with their places, the object and the weather. A key should still work, for example with **Test key**.
7. **Daily backup.** Switch on **Daily backup**. The next day, there is a new file in the folder. The photos are not saved a second time.
8. **Forget the folder on purpose.** This is where the app had crashed. Import the backup of your normal app. When the window **Your photos from the backup** comes, tap **Choose a folder** and go back without choosing one. The window is still there. Tap **Later**. The app goes on, and under **Global settings**, **Backup** you can choose the folder. Then the photos come.
9. **In the cloud, if you use one.** Do step 2 with a folder in your cloud. The photos wait for Wi-Fi, and a line says so.

The album **WikAiWalk** of your phone can show a photo twice after steps 3 and 6. That is expected: a photo that you remove only from WikAiWalk, or leave behind when you delete the app, stays there, and the backup brings a new copy. In the app itself, each photo should be there only once.

The steps for the fixes in 0.61.0 still count. If you haven't done them yet, you can do them with this version.
