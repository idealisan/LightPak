package gobridge

// Export the pure subscription/share-link logic to Kotlin as JSON strings.
// gomobile cannot bind Go structs, so every boundary value is a string.

import "encoding/json"

func ParseSubscription(body string) (string, error) {
	servers, err := parseSubscriptionBody([]byte(body))
	if err != nil {
		return "", err
	}
	data, err := json.Marshal(servers)
	if err != nil {
		return "", err
	}
	return string(data), nil
}

func FetchSubscription(url, name string) (string, error) {
	sub := subscriptionConfig{ID: newServerID(), Name: name, URL: url}
	servers, err := fetchSubscriptionNodes(sub)
	if err != nil {
		return "", err
	}
	data, err := json.Marshal(servers)
	if err != nil {
		return "", err
	}
	return string(data), nil
}

func ParseShareLink(line string) (string, error) {
	server, err := parseShareLink(line)
	if err != nil {
		return "", err
	}
	data, err := json.Marshal(server)
	if err != nil {
		return "", err
	}
	return string(data), nil
}

func ShareLink(serverJSON string) (string, error) {
	var server serverConfig
	if err := json.Unmarshal([]byte(serverJSON), &server); err != nil {
		return "", err
	}
	return shareLink(server)
}
