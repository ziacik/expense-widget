const { withSettingsGradle } = require("expo/config-plugins");

const WEAR_SETTINGS = `
include ':wear'
project(':wear').projectDir = new File(rootProject.projectDir, '../wear')
`;

module.exports = function withWearOs(config) {
	return withSettingsGradle(config, (settingsConfig) => {
		if (!settingsConfig.modResults.contents.includes("include ':wear'")) {
			settingsConfig.modResults.contents += WEAR_SETTINGS;
		}
		return settingsConfig;
	});
};
