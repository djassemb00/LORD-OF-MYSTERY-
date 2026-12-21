config = {
    canvasWidth = 675,
    canvasHeight = 540,
    settings = {
        --SOUND
		overallVolume = 50,
		effectVolume = 100,
		musicVolume = 50,
		playSoundInBackground = 1,
        disableDialogueSounds = 0,

        --GRAPHICS
        display = 1,
		resolution = 1,
		vSync = 1,
		crtStrength = 100,
		chromaticAberration = 1,
		filmGrain = 0,

        --GAMEPLAY
        skipAlreadySeen = 0,
	},
    defaultFont = 'data/fonts/ar.ttf', -- ARABIC PATCH (was data/fonts/12.ttf)
    defaultFontSize = 12,
}

function love.conf(t)
    t.identity = 'monster_girl_encounters'
    t.window.title = '\217\132\217\136\216\177\216\175 \216\167\217\132\216\186\216\167\217\133\216\182: Monster Girl Encounters' -- ARABIC PATCH
    t.window.width = 675
    t.window.height = 540
    t.window.fullscreen = false
    t.window.vsync = config.settings.vSync
    t.modules.physics = false
    t.modules.thread = false
    t.modules.video = false
end
